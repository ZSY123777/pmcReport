package com.pva.portal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目价值分析页面目录（与前端 Main.vue pageKey 对齐）。
 */
public final class PvaPageCatalog {

    public static final String UPLOAD_PAGE = "pvaUpload";    public static final String AUTO_FETCH_PAGE = "pvaAutoFetch";

    private static final List<String> VIEW_PAGE_KEYS = Collections.unmodifiableList(Arrays.asList(
            "pvaReport",
            "pvaDashboard",
            "pvaProjectList",
            "pvaInventoryEdit",
            "pvaBottleneckDetail",
            "pvaDemandSummary",
            "pvaProdDemandPlan",
            "pvaProdDemandPlanPersonal",
            "pvaMpBomMaintain",
            "pvaMpDemandSummary",
            "pvaMpAltGroupLarge",
            "pvaMrpPlanInput",
            "pvaMrpBomMaintain",
            "pvaMrpStockOpo",
            "pvaMrpInvUpload",
            "pvaMrpInventory",
            "pvaMrpRouting",
            "pvaMrpRun",
            "pvaMrpDemandGrid",
            "pvaMrpResult",
            "pvaMrpDemand",
            "pvaMrpSupply",
            "pvaMrpNetting",
            "pvaMrpException",
            "pvaMrpPurchase",
            "pvaMrpProduction"
    ));

    private PvaPageCatalog() {
    }

    public static List<Map<String, Object>> allPages() {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        add(list, UPLOAD_PAGE, "原始表上传", "项目价值分析", "/pvaUpload/");
        add(list, AUTO_FETCH_PAGE, "原始表自动抓取", "项目价值分析", "/pvaAutoFetch/");
        add(list, "pvaReport", "数据查询", "项目价值分析", "/pvaReport/");
        add(list, "pvaDashboard", "项目价值分析", "项目价值分析", "/pvaDashboard/");
        add(list, "pvaProjectList", "项目清单维护", "项目价值分析", "/pvaProjectList/");
        add(list, "pvaInventoryEdit", "SAP库存明细", "项目价值分析", "/pvaInventoryEdit/");
        add(list, "pvaOpoEdit", "OPO明细", "项目价值分析", "/pvaOpoEdit/");
        add(list, "pvaBottleneckDetail", "瓶颈明细", "瓶颈", "/pvaBottleneckDetail/");
        add(list, "pvaArrivalPlanSheet", "TOP7到料计划（飞书版）", "瓶颈", "/pvaArrivalPlanSheet/");
        add(list, "pvaArrivalPlanArchive", "TOP7瓶颈明细汇总", "瓶颈",
                "/pvaArrivalPlanArchive/");
        add(list, "pvaDataClean", "数据清洗", "瓶颈", "/pvaDataClean/");
        add(list, "pvaArrivalPlanMine", "TOP7瓶颈到料计划", "瓶颈",
                "/pvaArrivalPlanMine/");
        add(list, "pvaArrivalPlanMc", "TOP7瓶颈明细MC填写", "瓶颈",
                "/pvaArrivalPlanMc/");
        add(list, "pvaArrivalPlanBitable", "到料计划", "物料计划",
                "/pvaArrivalPlanBitable/");
        add(list, "pvaDemandSummary", "RD需求汇总", "瓶颈", "/pvaDemandSummary/");
        add(list, "pvaProdDemandPlan", "投产需求汇总", "生产计划", "/pvaProdDemandPlan/");
        add(list, "pvaProdDemandPlanPersonal", "投产需求个人填写", "生产计划",
                "/pvaProdDemandPlanPersonal/");
        add(list, "pvaMpBomMaintain", "BOM维护", "物料计划", "/pvaMpBomMaintain/");
        add(list, "pvaMpDemandSummary", "光学投产汇总", "物料计划", "/pvaMpDemandSummary/");
        add(list, "pvaMpAltGroupLarge", "大替代组维护", "物料计划", "/pvaMpAltGroupLarge/");
        add(list, "pvaMrpPlanInput", "计划输入", "MRP · 计划输入", "/pvaMrpPlanInput/");
        add(list, "pvaMrpBomMaintain", "BOM维护", "MRP · 基础参数", "/pvaMrpBomMaintain/");
        add(list, "pvaMrpStockOpo", "库存与在途", "MRP · 基础参数", "/pvaMrpStockOpo/");
        add(list, "pvaMrpInvUpload", "库存原始表上传", "MRP · 基础参数", "/pvaMrpInvUpload/");
        add(list, "pvaMrpInventory", "库存查询", "MRP · 基础参数", "/pvaMrpInventory/");
        add(list, "pvaMrpRouting", "制程参数", "MRP · 基础参数", "/pvaMrpRouting/");
        add(list, "pvaMrpRun", "运算触发", "MRP · 运算", "/pvaMrpRun/");
        add(list, "pvaMrpDemandGrid", "需求查询", "MRP · 需求与供给", "/pvaMrpDemandGrid/");
        add(list, "pvaMrpResult", "运算结果", "MRP · 缺口与结果", "/pvaMrpResult/");
        add(list, "pvaMrpDemand", "需求明细", "MRP · 需求与供给", "/pvaMrpDemand/");
        add(list, "pvaMrpSupply", "供给明细", "MRP · 需求与供给", "/pvaMrpSupply/");
        add(list, "pvaMrpNetting", "净需求扣减", "MRP · 需求与供给", "/pvaMrpNetting/");
        add(list, "pvaMrpException", "例外信息", "MRP · 建议与例外", "/pvaMrpException/");
        add(list, "pvaMrpPurchase", "采购建议", "MRP · 建议与例外", "/pvaMrpPurchase/");
        add(list, "pvaMrpProduction", "生产建议", "MRP · 建议与例外", "/pvaMrpProduction/");
        return Collections.unmodifiableList(list);
    }

    public static List<String> allPageKeys() {
        List<String> keys = new ArrayList<String>();
        for (Map<String, Object> page : allPages()) {
            keys.add(String.valueOf(page.get("pageKey")));
        }
        return keys;
    }

    public static List<String> viewPageKeys() {
        return VIEW_PAGE_KEYS;
    }

    private static void add(List<Map<String, Object>> list, String pageKey, String title,
                            String groupName, String path) {
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("pageKey", pageKey);
        item.put("title", title);
        item.put("groupName", groupName);
        item.put("path", path);
        list.add(item);
    }
}
