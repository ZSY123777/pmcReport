package com.poi.portal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理中心可授权页面目录（与前端 Main.vue pageKey 对齐）。
 */
public final class PortalPageCatalog {

    private PortalPageCatalog() {
    }

    public static List<Map<String, Object>> allPages() {
        List<Map<String, Object>> list = new ArrayList<>();
        add(list, "budget", "预算总览", "数据与计划", "/budget/");
        add(list, "outTH", "外发泰国", "数据与计划", "/outTH");
        add(list, "materialCost", "月度物耗", "数据与计划", "/materialCost");
        add(list, "mtrPartQuery", "料号查询", "数据与计划", "/mtrPartQuery/");
        add(list, "pvaUpload", "原始表上传", "项目价值分析", "/pvaUpload/");
        add(list, "pvaReport", "数据查询", "项目价值分析", "/pvaReport/");
        add(list, "pvaDashboard", "项目价值分析", "项目价值分析", "/pvaDashboard/");
        add(list, "pvaProjectList", "项目清单维护", "项目价值分析", "/pvaProjectList/");
        add(list, "bottleneck", "瓶颈集成", "脚本与工具", "/bottleneck");
        add(list, "modelProdSales", "产销汇总", "脚本与工具", "/modelProdSales");
        add(list, "webFetch", "工单统计批量", "脚本与工具", "/webFetch/");
        add(list, "webFetch2", "工单制程批量", "脚本与工具", "/webFetch2/");
        add(list, "agentCommand", "测试 Agent", "测试页面", "/agentCommand/");
        add(list, "scriptVault", "宏 Excel 版本库", "文件与版本", "/scriptVault");
        add(list, "fileVault", "文件库", "文件与版本", "/fileVault/");
        add(list, "lplan", "物料总需求", "其他", "/lplan");
        add(list, "demandPlan", "产销表（线上）", "其他", "/demandPlan");
        add(list, "order", "Order", "其他", "/order");
        add(list, "allocate", "Allocate", "其他", "/allocate");
        add(list, "arrivePlanFill", "到料计划展开", "其他", "/arrivePlanFill/");
        add(list, "bomCalc", "替代组分组", "其他", "/bomCalc");
        add(list, "gapSwap", "GAP Swap", "其他", "/gapSwap");
        add(list, "userManage", "用户管理", "系统与权限", "/userManage/");
        add(list, "botNotify", "机器人配置", "系统与权限", "/botNotify/");
        add(list, "deployVersion", "版本中控", "系统与权限", "/deployVersion/");
        return Collections.unmodifiableList(list);
    }

    public static List<String> allPageKeys() {
        List<String> keys = new ArrayList<>();
        for (Map<String, Object> p : allPages()) {
            keys.add(String.valueOf(p.get("pageKey")));
        }
        return keys;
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
