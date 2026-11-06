package com.pva.excel;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 查询/导出列与最终版《项目价值分析》Excel 表头对齐。
 * 导入仍使用 {@link PvaTableRegistry}，此处只影响展示。
 */
public final class PvaOriginalLayout {

    private static final Map<String, List<Col>> LAYOUTS;

    static {
        Map<String, List<Col>> map = new LinkedHashMap<String, List<Col>>();
        map.put("inventory", inventory());
        map.put("rdConsume", rdConsume());
        map.put("opo", opo());
        map.put("wip", wip());
        map.put("doWip", doWip());
        map.put("doWipProject", doWipProject());
        map.put("projectList", projectList());
        map.put("projectBudget", projectBudget());
        map.put("pr", pr());
        LAYOUTS = Collections.unmodifiableMap(map);
    }

    private PvaOriginalLayout() {
    }

    public static List<Col> columns(String reportKey) {
        return LAYOUTS.get(reportKey);
    }

    public static final class Col {
        public final String header;
        public final String[] sources;

        Col(String header, String... sources) {
            this.header = header;
            this.sources = sources;
        }
    }

    private static Col c(String header, String... sources) {
        return new Col(header, sources);
    }

    private static List<Col> inventory() {
        return Arrays.asList(
                c("辅助列", "辅助列"),
                c("周别", "周别"),
                c("物料分类", "物料分类", "MaterialCategoryDesc"),
                c("归属", "归属"),
                c("工厂", "Plant"),
                c("类", "MaterialField", "物料字段"),
                c("物料号", "MaterialNo"),
                c("物料描述", "MaterialDesc"),
                c("仓库", "StorageLocation"),
                c("描述", "StorageLocationDesc"),
                c("数量", "StockQty"),
                c("30天内", "Qty0To30Days"),
                c("31-60天", "Qty31To60Days"),
                c("61-90天内", "Qty61To90Days"),
                c("180天内", "Qty91To180Days"),
                c("181-360天", "Qty181To360Days"),
                c("361-540天", "Qty361To540Days"),
                c("541天以上", "QtyOver541Days"),
                c("价值", "GroupTotalAmt"),
                c("价值-本月", "价值-本月", "GroupTotalAmt"),
                c("单价", "单价"),
                c("30天内金额", "AmtWithin30Days"),
                c("31-60天金额", "Amt31To60Days"),
                c("90天内金额", "Amt61To90Days"),
                c("180天内金额", "AmtWithin180Days"),
                c("181-360天金额", "Amt181To360Days"),
                c("361-540天金额", "Amt361To540Days"),
                c("541天以上金额", "AmtOver541Days"),
                c("<1年金额", "<1年金额"),
                c(">1年金额", ">1年金额"),
                c("项目组", "项目组"),
                c("项目", "项目", "ProjectName", "ProjectLookup"),
                c("物料归属", "物料归属", "MaterialBelong"),
                c("处理建议", "处理建议", "Advice"),
                c("公用/专用", "公用/专用", "SharedType"),
                c("备注", "备注", "Remark"),
                c("消耗规则", "消耗规则", "ConsumeRule"),
                c("消耗原因备注", "消耗原因备注", "ConsumeRemark"),
                c("是否策略", "是否策略"),
                c("项目阶段", "项目阶段"),
                c("是否转产", "是否转产"),
                c("状态2", "状态2"),
                c("PM", "PM"),
                c("PDM", "PDM"),
                c("MC", "MC"),
                c("PC", "PC", "Pc"),
                c("项目号", "项目号", "ProjectNo"),
                c("物料分类", "MaterialCategory"),
                c("物料分类描述", "MaterialCategoryDesc"),
                c("物料组编号", "MaterialGroupCode"),
                c("物料组描述", "MaterialGroupDesc"),
                c("品类", "CategoryL1"),
                c("TOP1机种描述", "Model"),
                c("大替代组", "MainAlternateGroup"),
                c("TOP1需求数量", "Top1DemandQty"),
                c("上期消耗规则", "上期消耗规则", "PrevConsumeRule"),
                c("提交人", "LastSubmitUser"),
                c("提交时间", "LastSubmitTime"),
                c("是否已完成更新", "UpdatedFlag")
        );
    }

    private static List<Col> rdConsume() {
        return Arrays.asList(
                c("工厂", "Plant"),
                c("期间", "PeriodMonth"),
                c("物料号", "MaterialNo"),
                c("物料描述", "MaterialDesc"),
                c("全部数量", "Qty"),
                c("报表货币值", "ReportCurrencyAmt"),
                c("凭证抬头文本", "HeaderText"),
                c("物料凭证", "MaterialDoc"),
                c("CO凭证编号", "CoDocNo"),
                c("移动类型", "MoveType"),
                c("移动类型描述", "MoveTypeDesc"),
                c("名称", "NameText"),
                c("申请工单料号", "ApplyWoMaterial"),
                c("申请工单数量", "ApplyWoQty"),
                c("订单号", "OrderNo"),
                c("订单描述", "OrderDesc"),
                c("项目号", "ProjectNo"),
                c("项目描述", "ProjectDesc"),
                c("总账科目", "GlAccount"),
                c("总帐科目描述", "GlAccountDesc"),
                c("成本中心", "CostCenter"),
                c("成本中心描述", "CostCenterDesc"),
                c("采购凭证", "PurchaseDoc"),
                c("过账日期", "PostingDate"),
                c("凭证编号", "VoucherNo"),
                c("行项目", "LineItem"),
                c("分配", "Assignment"),
                c("物料类型", "MaterialType"),
                c("评估类", "ValuationClass"),
                c("费用类型1", "FeeType1"),
                c("品类三", "CategoryL3"),
                c("折算汇率", "FxRate"),
                c("报表货币值￥", "ReportCnyAmt"),
                c("项目描述（维护）", "MaintProjectName"),
                c("维护项目号", "MaintProjectNo"),
                c("项目团队", "ProjectTeam"),
                c("费用类型1", "FeeType12"),
                c("费用类型2", "FeeType2"),
                c("费用类型-最终", "FeeTypeFinal"),
                c("费用大类", "FeeCategory"),
                c("25年工单", "WoYear2025"),
                c("特殊调整", "SpecialAdj"),
                c("费用类型-入库拆分", "FeeTypeInboundSplit"),
                c("费用类型3", "FeeType3"),
                c("费用类型细化", "FeeTypeDetail"),
                c("备注", "Remark"),
                c("ECX报废-细化", "EcxScrapDetail"),
                c("报废原因", "ScrapReason")
        );
    }

    private static List<Col> opo() {
        return Arrays.asList(
                c("周别", "周别"),
                c("物料分类", "物料分类"),
                c("项目组", "项目组"),
                c("PDM", "PDM"),
                c("项目", "项目", "ProjectName", "ProjectLookup"),
                c("工厂", "工厂"),
                c("归属", "归属", "CompanyCode"),
                c("年", "Year"),
                c("月", "Month"),
                c("采购订单", "PurchaseOrder"),
                c("供应商名称", "VendorName"),
                c("本位币材料总额", "LocalCurrencyMaterialAmt"),
                c("物料组", "MaterialGroup"),
                c("采购组", "PurchasingGroup"),
                c("类别", "Category"),
                c("物料号", "MaterialNo"),
                c("版本号", "MaterialVersion"),
                c("供应商代码", "VendorCode"),
                c("物料描述", "MaterialDesc"),
                c("采购订单数量", "PoQty"),
                c("计量单位", "Uom"),
                c("已交货数量", "DeliveredQty"),
                c("已交货金额", "DeliveredAmt"),
                c("未清数量", "OpenQty"),
                c("净价", "NetPrice"),
                c("货币", "Currency"),
                c("本位币汇率", "LocalCurrencyRate"),
                c("USD汇率", "UsdRate"),
                c("材料总额", "MaterialAmt"),
                c("工程费等总额", "EngineeringFeeAmt"),
                c("USD材料总额", "UsdMaterialAmt"),
                c("本位币工程费等总额", "LocalCurrencyEngineeringFeeAmt"),
                c("USD工程费等总额", "UsdEngineeringFeeAmt"),
                c("本位币总额", "LocalCurrencyTotalAmt"),
                c("USD总额", "UsdTotalAmt"),
                c("创建人员名称", "CreatorName"),
                c("采购申请单号", "PrNo"),
                c("PR行项目号", "PrItemNo"),
                c("PR科目分配类别", "PrAcctAssignmentCat"),
                c("PR项目类别", "PrItemCategory"),
                c("PR凭证类型", "PrDocType"),
                c("PR凭证日期", "PrDocDate"),
                c("PR审批日期", "PrApprovalDate"),
                c("PO审批日期", "PoApprovalDate"),
                c("PR审批转PO审批时间差", "PrToPoApprovalDays"),
                c("PO重复审批状态", "PoReApprovalStatus"),
                c("创建日期", "PoCreateDate"),
                c("交货日期", "DeliveryDate"),
                c("行项目号", "ItemNo"),
                c("订单类型", "OrderType"),
                c("审批状态", "ApprovalStatus"),
                c("科目分配类别", "AcctAssignmentCat"),
                c("项目类别", "ItemCategory"),
                c("PR申请人", "PrRequester"),
                c("PR创建人", "PrCreator"),
                c("总账科目", "GlAccount"),
                c("成本中心", "CostCenter"),
                c("单价", "单价"),
                c("价值-本月", "价值-本月"),
                c("项目号", "项目号", "ProjectNo"),
                c("是否策略", "是否策略"),
                c("PM", "PM"),
                c("MC", "MC"),
                c("PC", "PC"),
                c("是否转产", "是否转产"),
                c("是否取消 (MC选序列)", "是否取消"),
                c("备注（MC手动填写备注）", "备注"),
                c("采购回复", "采购回复"),
                c("品类", "品类"),
                c("物料组描述", "物料组描述", "MaterialGroupDesc"),
                c("总需求 TOP1 项目（6个月）", "总需求 TOP1 项目（6个月）")
        );
    }

    private static List<Col> wip() {
        return Arrays.asList(
                c("周别", "周别"),
                c("产品组", "产品组"),
                c("PDM", "PDM"),
                c("工单归类", "工单归类"),
                c("工厂", "Plant"),
                c("项目组", "ProjectGroup", "项目组"),
                c("投产年份", "ProductionYear"),
                c("投料季度", "IssueQuarter"),
                c("投料月份", "IssueMonth"),
                c("项目代码", "ProjectCode"),
                c("项目号", "项目号"),
                c("项目名称", "ProjectName"),
                c("工单类型", "WoType"),
                c("工单编号", "WoNo"),
                c("工单状态", "WoStatus"),
                c("生产线别", "ProductionLine"),
                c("料号", "MaterialNo"),
                c("版本", "Version"),
                c("工单目的", "WoPurpose"),
                c("创建时间", "CreateTime"),
                c("投料时间", "IssueTime"),
                c("结案时间", "CloseTime"),
                c("投料数量", "IssueQty"),
                c("产出良品数量", "GoodOutputQty"),
                c("产出不良品数量", "DefectOutputQty"),
                c("报废数量", "ScrapQty"),
                c("WIP数量", "WipQty"),
                c("产出良品金额", "GoodOutputAmt"),
                c("产出不良品金额", "DefectOutputAmt"),
                c("标准成本（移动均价）", "StdCostMovingAvg"),
                c("标准成本（最新采购价）", "StdCostLatestPo"),
                c("投料总金额", "IssueTotalAmt"),
                c("产出总金额", "OutputTotalAmt"),
                c("WIP总金额", "WipTotalAmt"),
                c("需求人", "Requester"),
                c("创建人", "Creator"),
                c("工单数量", "WoQty"),
                c("制程端", "ProcessEnd"),
                c("预估良率", "EstimatedYield"),
                c("待产出良品数量", "PendingGoodQty"),
                c("待产出良品金额", "PendingGoodAmt"),
                c("上周WIP总金额", "上周WIP总金额"),
                c("本周WIP总金额", "本周WIP总金额", "WipTotalAmt"),
                c("差异", "差异")
        );
    }

    private static List<Col> doWip() {
        return Arrays.asList(
                c("项目", "项目", "ProjectLookup"),
                c("订单", "OrderNo"),
                c("项目编号", "ProjectNo"),
                c("月", "PeriodMonth"),
                c("评估视图", "ValuationView"),
                c("订单类型", "OrderType"),
                c("订单类别", "OrderCategory"),
                c("公司代码", "CompanyCode"),
                c("工厂", "Plant"),
                c("物料编号", "MaterialNo"),
                c("物料组1", "MaterialGroup1"),
                c("描述", "Description"),
                c("类型", "TypeCode"),
                c("类型描述", "TypeDesc"),
                c("系统状态", "SystemStatus"),
                c("系统状态", "SystemStatus2"),
                c("创建日期", "CreateDate"),
                c("总实际成本", "TotalActualCost"),
                c("实际成本借方", "ActualCostDebit"),
                c("实际成本贷方", "ActualCostCredit"),
                c("计划的输出数量", "PlannedOutputQty"),
                c("实际输出数量", "ActualOutputQty"),
                c("实际下达日期", "ActualReleaseDate")
        );
    }

    private static List<Col> doWipProject() {
        return Arrays.asList(
                c("物料组1", "MaterialGroup1"),
                c("描述", "Description"),
                c("项目", "ProjectName")
        );
    }

    private static List<Col> projectList() {
        return Arrays.asList(
                c("代码", "ProjectCode"),
                c("名称", "ProjectName"),
                c("阶段", "Phase"),
                c("说明", "Remark"),
                c("PM", "Pm"),
                c("TL", "Tl"),
                c("PDM", "Pdm"),
                c("PLM", "Plm"),
                c("状态", "Status"),
                c("述职", "ReportDuty"),
                c("类型", "ProjectType"),
                c("产品组", "ProductGroup"),
                c("生产工单类型", "ProductionWoType"),
                c("项目行标", "ProjectRowMark"),
                c("创建时间", "CreateTime"),
                c("项目简码", "ProjectShortCode"),
                c("平台", "Platform"),
                c("项目代号", "ProjectAlias"),
                c("制造部项目名称", "MfgProjectName"),
                c("项目组简称", "ProjectGroupShortName"),
                c("项目保密等级", "SecurityLevel"),
                c("项目团队", "ProjectTeam"),
                c("Gen", "Gen"),
                c("MC", "Mc"),
                c("PC", "Pc"),
                c("PDM2", "Pdm2"),
                c("PM2", "Pm2"),
                c("转产状态", "TransferStatus"),
                c("状态2", "Status2"),
                c("清单内/外", "ListInOut"),
                c("产品组4", "ProductGroup4"),
                c("项目名称合并", "ProjectNameMerged"),
                c("已更新", "UpdatedFlag"),
                c("最后更新", "LastUpdateUser")
        );
    }

    private static List<Col> projectBudget() {
        return Arrays.asList(
                c("年份", "BudgetYear"),
                c("产品组", "ProductGroup"),
                c("项目", "ProjectName"),
                c("预算", "BudgetAmt")
        );
    }

    private static List<Col> pr() {
        return Arrays.asList(
                c("厂区", "PlantArea"),
                c("下单时间", "OrderTime"),
                c("TargetTime", "TargetTime"),
                c("下单类型", "OrderType"),
                c("mainMtrCode", "MainMtrCode"),
                c("料号", "MaterialNo"),
                c("版本", "MaterialVersion"),
                c("描述", "Description"),
                c("MtrPhase", "MtrPhase"),
                c("下单数量", "OrderQty"),
                c("PRIES", "Pries"),
                c("使用目的", "Purpose"),
                c("项目名称", "ProjectName"),
                c("项目阶段", "ProjectPhase"),
                c("供应商", "VendorCode"),
                c("需求人", "Requester"),
                c("提单人", "Submitter"),
                c("PR号", "PrNo"),
                c("FormName", "FormName"),
                c("SAPPRFormName", "SapPrFormName")
        );
    }
}
