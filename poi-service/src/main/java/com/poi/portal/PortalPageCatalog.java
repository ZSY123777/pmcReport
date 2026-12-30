package com.poi.portal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 管理中心可授权页面目录（与前端 Main.vue pageKey 对齐）。
 * 项目价值分析（pva*）页面在 pva-service 的 PvaPageCatalog 维护。
 */
public final class PortalPageCatalog {

    /** 机种产销 · 普通用户（仅本人数据；可看终表历史） */
    public static final String PAGE_MODEL_PROD_SALES = "modelProdSales";
    /** 机种产销 · 管理用户（看全部 + 可产销汇总） */
    public static final String PAGE_MODEL_PROD_SALES_MANAGER = "modelProdSalesManager";

    private PortalPageCatalog() {
    }

    public static List<Map<String, Object>> allPages() {
        List<Map<String, Object>> list = new ArrayList<>();
        add(list, "quarterlyReport", "Y26季度报告", "费用相关", "/quarterlyReport/");
        add(list, "budget", "预算总览", "数据与计划", "/budget/");
        add(list, "outTH", "外发泰国", "数据与计划", "/outTH");
        add(list, "materialCost", "月度物耗", "数据与计划", "/materialCost");
        add(list, "smtDeliveryRate", "SMT交付达成率", "物料计划", "/smtDeliveryRate/");
        add(list, "pcbDeliveryRate", "PCB达成率", "物料计划", "/pcbDeliveryRate/");
        add(list, "mtrPartQuery", "料号对应项目查询", "料号与机种关联", "/mtrPartQuery/");
        add(list, "modelProjQuery", "机种项目物料关系查询", "料号与机种关联",
                "https://rdcs.innolight.com:20080/vue/old-vue2/#/Model/ModelProjQuery");
        add(list, "materialStockExport", "材料库存", "MRP · MRP数据源", "/materialStockExport/");
        add(list, "rdDemandShare", "RD需求共享", "MRP · MRP数据源", "/rdDemandShare/");
        // TOP7 到料（实现于 pva-service；此处同步登记，矩阵/报表在 PVA 未升级时仍能列页）
        add(list, "pvaArrivalPlanArchive", "TOP7瓶颈明细汇总", "瓶颈", "/pvaArrivalPlanArchive/");
        add(list, "pvaDataClean", "数据清洗", "瓶颈", "/pvaDataClean/");
        add(list, "pvaArrivalPlanMine", "TOP7瓶颈到料计划", "瓶颈", "/pvaArrivalPlanMine/");
        add(list, "pvaArrivalPlanMc", "TOP7瓶颈明细MC填写", "瓶颈", "/pvaArrivalPlanMc/");
        add(list, "pvaArrivalPlanBitable", "到料计划", "物料计划", "/pvaArrivalPlanBitable/");
        add(list, "pvaArrivalPlanSheet", "TOP7到料计划（飞书版）", "瓶颈", "/pvaArrivalPlanSheet/");
        add(list, "bottleneck", "瓶颈集成", "脚本与工具", "/bottleneck");
        add(list, PAGE_MODEL_PROD_SALES, "产销汇总（普通）", "脚本与工具", "/modelProdSales");
        add(list, PAGE_MODEL_PROD_SALES_MANAGER, "产销汇总（管理）", "脚本与工具", "/modelProdSales");
        add(list, "webFetch", "工单统计批量", "脚本与工具", "/webFetch/");
        add(list, "webFetch2", "工单制程批量", "脚本与工具", "/webFetch2/");
        add(list, "agentCommand", "测试 Agent", "测试页面", "/agentCommand/");
        add(list, "scriptVault", "宏 Excel 版本库", "文件存储", "/scriptVault");
        add(list, "macroInject", "宏注入", "文件存储", "/macroInject/");
        add(list, "fileVault", "文件库", "文件存储", "/fileVault/");
        add(list, "mtrMirrorProject", "项目关系", "文件存储", "/mtrMirrorProject/");
        add(list, "mtrMirrorBasic", "物料基础", "文件存储", "/mtrMirrorBasic/");
        add(list, "mtrMirrorMpn", "制造商料号", "文件存储", "/mtrMirrorMpn/");
        add(list, "mtrMirrorRevs", "物料版本", "文件存储", "/mtrMirrorRevs/");
        add(list, "lplan", "物料总需求", "其他", "/lplan");
        add(list, "demandPlan", "产销表（线上）", "其他", "/demandPlan");
        add(list, "order", "Order", "其他", "/order");
        add(list, "allocate", "Allocate", "其他", "/allocate");
        add(list, "arrivePlanFill", "到料计划展开", "其他", "/arrivePlanFill/");
        add(list, "bomCalc", "替代组分组", "其他", "/bomCalc");
        add(list, "gapSwap", "GAP Swap", "其他", "/gapSwap");
        add(list, "userManage", "账号管理", "系统与权限", "/userManage/");
        add(list, "accessMatrix", "权限矩阵", "系统与权限", "/accessMatrix/");
        add(list, "permReport", "权限报表", "系统与权限", "/permReport/");
        add(list, "menuConfig", "菜单配置", "系统与权限", "/menuConfig/");
        add(list, "orgChart", "组织架构图", "系统与权限", "/orgChart/");
        add(list, "talentReview", "组织人才盘点", "系统与权限", "/talentReview/");
        add(list, "botNotify", "机器人配置", "系统与权限", "/botNotify/");
        add(list, "feishuManage", "飞书管理", "系统与权限", "/feishuManage/");
        add(list, "deployVersion", "版本中控", "系统与权限", "/deployVersion/");
        add(list, "sysDevProgress", "系统开发进度汇总", "物料组管理", "/sysDevProgress/");
        add(list, "sysRecords", "系统记录中心", "系统与权限", "/sysRecords/");
        add(list, "scheduledTasks", "定时任务", "系统与权限", "/scheduledTasks/");
        // 菜单配置里的「待开发」页（custom=true）：登记进目录才能在权限管理里勾选，
        // 否则去掉 custom 放行后这些项对非超管永远不可见。
        add(list, "mpBasicData", "物料主数据", "物料计划 · 主数据", "/mpBasicData/");
        add(list, "mpProjectBom", "项目BOM清单", "物料计划 · 主数据", "/mpProjectBom/");
        add(list, "mpAltMaterialLib", "替代料库（待开发）", "物料计划 · 主数据", "");
        add(list, "mpStockOpoQuery", "库存/OPO数据查询", "物料计划 · 主数据", "/mpStockOpoQuery/");
        add(list, "mpProjSapModel", "机种维护", "生产计划 · 机种维护", "/mpProjSapModel/");
        add(list, "mpPartReconcile", "料号对账（待开发）", "物料计划 · 主数据", "");
        add(list, "mpReqMgmt", "需求管理", "物料计划 · 物料需求", "/mpReqMgmt/");
        add(list, "mpPlanCalc", "物料计划", "物料计划 · 物料需求", "/mpPlanCalc/");
        add(list, "mpOrderDelivery", "下单与交期跟踪", "物料计划 · 下单跟踪", "/mpOrderDelivery/");
        add(list, "mpBottleneckBoard", "瓶颈物料看板", "物料计划 · 缺料风险", "/mpBottleneckBoard/");
        add(list, "mpExpiryRecheck", "过期重检", "物料计划 · SMT相关", "/mpExpiryRecheck/");
        add(list, "twInventoryBoard", "盘点结果", "调拨仓 · 库存管理", "/twInventoryBoard/");
        add(list, "twOutsourceCoord", "外协调料", "调拨仓 · 调拨管理", "/twOutsourceCoord/");
        add(list, "userManagePageAccess", "权限管理", "系统与权限 · 账号与权限", "/userManage/");
        return Collections.unmodifiableList(list);
    }

    /**
     * 项目价值分析等页面由 pva-service 提供目录，但角色勾选仍写入本库 portal_role_page。
     * 保存时必须放行，否则矩阵一保存就会把已有 pva* 权限静默清掉。
     */
    public static List<String> externalAssignablePageKeys() {
        return Arrays.asList(
                "pvaUpload",
                "pvaAutoFetch",
                "pvaReport",
                "pvaDashboard",
                "pvaProjectList",
                "pvaInventoryEdit",
                "pvaBottleneckDetail",
                "pvaArrivalPlanSheet",
                "pvaArrivalPlanArchive",
                "pvaDataClean",
                "pvaArrivalPlanMine",
                "pvaArrivalPlanMc",
                "pvaArrivalPlanBitable",
                "pvaDemandSummary",
                "pvaProdDemandPlan",
                "pvaProdDemandPlanPersonal",
                "pvaOpoEdit",
                "pvaMpBomMaintain",
                "pvaMpDemandSummary",
                "pvaMpAltGroupLarge",
                "pvaMrpRun",
                "pvaMrpInvUpload",
                "pvaMrpInventory",
                "pvaMrpResult",
                "pvaMrpDemand",
                "pvaMrpSupply",
                "pvaMrpNetting",
                "pvaMrpException",
                "pvaMrpPurchase",
                "pvaMrpProduction"
        );
    }

    public static List<String> allPageKeys() {
        List<String> keys = new ArrayList<>();
        for (Map<String, Object> p : allPages()) {
            keys.add(String.valueOf(p.get("pageKey")));
        }
        return keys;
    }

    /** 角色菜单矩阵可勾选并落库的全部 pageKey（本服务目录 + PVA 外置目录）。 */
    public static Set<String> allAssignablePageKeys() {
        LinkedHashSet<String> keys = new LinkedHashSet<>(allPageKeys());
        keys.addAll(externalAssignablePageKeys());
        return keys;
    }

    /** 全员默认角色：含产销汇总普通，不含管理（避免默认人人可汇总） */
    public static List<String> defaultRolePageKeys() {
        List<String> keys = new ArrayList<>(allPageKeys());
        keys.remove(PAGE_MODEL_PROD_SALES_MANAGER);
        // 数据清洗：能上传并改写别人的表，必须显式授权，不能默认全公司可见。
        // 管理员在「权限矩阵」里勾选 pvaDataClean 之后才能看到入口、才能上传。
        keys.remove("pvaDataClean");
        // 宏注入会改写用户上传文件里的宏，必须在权限矩阵里显式勾选。
        keys.remove("macroInject");
        return keys;
    }

    public static boolean isModelProdSalesAccessKey(String pageKey) {
        return PAGE_MODEL_PROD_SALES.equals(pageKey)
                || PAGE_MODEL_PROD_SALES_MANAGER.equals(pageKey);
    }

    private static void add(List<Map<String, Object>> list, String pageKey, String title, String groupName, String path) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pageKey", pageKey);
        m.put("title", title);
        m.put("groupName", groupName);
        m.put("path", path);
        list.add(m);
    }
}
