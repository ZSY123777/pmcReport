package com.poi.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.AgentBusiness;
import com.poi.mapper.AgentBusinessMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 测试 Agent 页面的业务目录：落库可维护，页面按库内清单展示与下发。
 * 空表首次启动自动灌入初始业务（与前端的旧硬编码清单保持一致），
 * 之后可在库里新增 / 停用（enabled=0）/ 改排序，无需改前端。
 */
@Slf4j
@Service
public class AgentBusinessService {

    @Autowired
    private AgentBusinessMapper businessMapper;

    @Autowired
    private ObjectMapper objectMapper;

    private final Object seedLock = new Object();

    @PostConstruct
    public void init() {
        try {
            ensureSeeded();
        } catch (Exception e) {
            log.warn("Agent 业务目录初始化跳过（表可能尚未创建，请先执行 sql/agent_business.sql）: {}", e.getMessage());
        }
    }

    /** 空表灌入初始业务（幂等）。 */
    public void ensureSeeded() {
        synchronized (seedLock) {
            Long count;
            try {
                count = businessMapper.selectCount(new LambdaQueryWrapper<>());
            } catch (Exception e) {
                throw new IllegalStateException("agent_business 表不可用，请先执行 sql/agent_business.sql: " + e.getMessage(), e);
            }
            if (count != null && count > 0) {
                return;
            }
            seedDefaults();
        }
    }

    /** 启用业务清单（前端展示 + 下发用），按 sort_order 排序。 */
    public List<Map<String, Object>> listEnabled() {
        ensureSeeded();
        List<AgentBusiness> rows = businessMapper.selectList(
                new LambdaQueryWrapper<AgentBusiness>()
                        .eq(AgentBusiness::getEnabled, true)
                        .orderByAsc(AgentBusiness::getSortOrder)
                        .orderByAsc(AgentBusiness::getId));
        if (rows == null) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (AgentBusiness row : rows) {
            out.add(toFrontView(row));
        }
        return out;
    }

    /** 转成前端「测试 Agent」页直接消费的结构（与旧 COMMANDS 项键名一致）。 */
    private Map<String, Object> toFrontView(AgentBusiness b) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("commandCode", b.getCommandCode());
        m.put("name", b.getName());
        m.put("type", b.getType());
        m.put("runtime", b.getRuntime());
        m.put("icon", b.getIcon());
        m.put("needsParams", Boolean.TRUE.equals(b.getNeedsParams()));
        m.put("paramLabel", b.getParamLabel());
        m.put("businessType", b.getBusinessType());
        m.put("commandId", b.getCommandId());
        m.put("ready", Boolean.TRUE.equals(b.getReady()));
        m.put("cycle", b.getCycle());
        m.put("nextRun", b.getNextRun());
        m.put("defaultParam", b.getDefaultParam());
        m.put("flowChain", parseStringList(b.getFlowChainJson()));
        m.put("detailSteps", parseStringList(b.getDetailStepsJson()));
        m.put("runtimeNote", b.getRuntimeNote());
        m.put("shortDesc", b.getShortDesc());
        m.put("description", b.getDescription());
        return m;
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            @SuppressWarnings("unchecked")
            List<String> items = objectMapper.readValue(json, List.class);
            return items == null ? Collections.emptyList() : items;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private void seedDefaults() {
        log.info("agent_business 表为空，灌入初始业务目录…");
        LocalDateTime now = LocalDateTime.now();

        insert(biz(1, "portal_icord", "thursday_work_order_full_download", "icord工单导出",
                "scheduled", "web", "📋", false, "", "PORTAL-WORKORDER-001", false,
                "每周四 09:00", "每周四 09:00", null,
                list("iPortal登录", "iCoRD", "生产/工单信息(苏州)", "填工单号", "页面内查询", "Excel导出", "暂存", "飞书"),
                list("打开浏览器，登录 iPortal", "进入 iCoRD 系统", "打开「生产 / 工单信息(苏州)」",
                        "填写工单号（如 FO6841268L01）", "点击页面内「查询」", "导出 Excel",
                        "文件暂存到 Agent 目录", "poi-service 推送飞书"),
                "网页执行：主要在 Chrome 内完成页面点击与导出。",
                "iPortal → iCoRD → 工单信息(苏州) → 查询 → Excel → 飞书",
                "完整链路：下发 portal_icord → Agent 登录 iPortal → 进 iCoRD → 生产/工单信息(苏州) → 填 FO6841268L01 → 点页面内「查询」→ Excel导出 → 暂存 → poi-service 推飞书。查询反馈用同一 commandId=PORTAL-WORKORDER-001。",
                now));

        insert(biz(2, "out_th_export", "project_value_analysis_download", "外发泰国台账导出",
                "scheduled", "web", "🌏", false, "", "OUTTH-EXPORT-001", true,
                "每周四 10:00", "每周四 10:00", null,
                list("iPortal登录", "iCoRD", "物料/外发泰国", "切/outTH/", "文件库登录", "扩展/导出", "开始导出", "暂存", "飞书"),
                list("打开浏览器，登录 iPortal", "进入 iCoRD 系统", "打开「物料 / 外发泰国」",
                        "切换到 /outTH/ 路径", "完成文件库登录（如需要）", "打开扩展 / 导出",
                        "点击开始导出", "文件暂存 → 推送飞书"),
                "正式环境在 Ubuntu 本机打开浏览器执行（iPortal → iCoRD → 外发泰国 → 导出）。本地 Windows 仍走 Maa。",
                "iPortal → iCoRD → 外发泰国 → 扩展导出 → 飞书",
                "完整链路：下发 out_th_export → Agent 登录 iPortal → 进 iCoRD → 物料/外发泰国 → 切 /outTH/ → 文件库登录 → 扩展/导出 → 开始导出 → 暂存 → poi-service 推飞书。查询反馈用同一 commandId=OUTTH-EXPORT-001。",
                now));

        insert(biz(3, "wms_flux_material_stock", "wms_flux_material_stock_export", "WMS材料库存导出（新）",
                "manual", "web", "🏭", false, "", "WMS-FLUX-MATERIAL-STOCK-001", true,
                "手动触发", "联调可用", "",
                list("打开iPortal", "点WMS(新)/直开", "FLUX登录", "仓库确认", "PMC材料库存查询", "厂区多选查询", "全选导出", "暂存", "入库材料库存", "PMC推群"),
                list("打开或激活 Chrome", "打开 iPortal 门户并登录", "点击 WMS(新)，失败则直开 FLUX URL",
                        "账号 E265P4 登录（强制登录/选择仓库确认）", "菜单 → PMC操作 → 材料库存查询(新-PMC)",
                        "当前厂区勾选：本地仅 2000，生产 1000/2000/5000/5001 并查询",
                        "耐心等待数据加载（每20秒截图识别「总数 N>0」；本地最长10分钟 / 生产最长20分钟；出数立刻下一步）",
                        "正常尺寸：表头全选→导出→导出所选→确认所有页→导出配置「导出」→后台下载「下载」→等完成再下文件并暂存",
                        "poi-service 自动解析入库「材料库存」（原文件归档，可全量导出）",
                        "推送飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3"),
                "正式环境在 Ubuntu 本机打开浏览器执行 FLUX。本地 Windows 仍走 Maa。SUCCESS 后自动导入材料库存页。",
                "iPortal → FLUX WMS → PMC材料库存 → 导出 → 入库材料库存页 → PMC飞书",
                "完整链路：打开门户 → WMS(新)/直开 FLUX → E265P4 登录 → PMC材料库存查询(新-PMC) → 厂区（本地仅 2000，生产 1000/2000/5000/5001）查询 → 全选导出 → 暂存 → poi-service 自动解析入库「材料库存」并推飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3。",
                now));

        insert(biz(4, "wms_material_stock", "wms_material_stock_export", "WMS材料库存导出（旧）",
                "manual", "web", "🏭", true, "料号", "WMS-MATERIAL-STOCK-001", true,
                "手动触发", "联调可用", "100-0002",
                list("打开server21", "厂区苏州登录", "原料仓管理", "材料库存查询", "料号/fac搜索", "点Total新标签", "导出All库存", "暂存", "PMC推群"),
                list("打开或激活 Chrome", "打开 WMS 登录页", "账号 E11073 登录（厂区苏州）",
                        "打开材料库存查询页", "填写料号、fac=1000 并搜索", "点 Total（新开物料追溯标签）",
                        "留在新标签，不回查询页", "点击「导出All库存」并暂存", "推送飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3"),
                "正式环境在 Ubuntu 本机打开浏览器执行旧 server21（Total 新开标签后点「导出All库存」）。本地 Windows 仍走 Maa。",
                "WMS(旧) → 材料库存查询 → Total新标签导出 → PMC 飞书群",
                "完整链路（旧）：打开 server21 → 厂区苏州登录 → 材料库存查询 → 料号/fac 搜索 → 点 Total 新开标签 → 在新标签点导出All库存 → 暂存后推飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3。生产 Ubuntu 与外发泰国同为本机 Playwright。",
                now));

        insert(biz(5, "sap_zppr041", "sap_zppr041_stock_query", "SAP物料库存综合查询",
                "scheduled", "desktop", "📊", false, "", "SAP-ZPPR041-001", true,
                "每周（海霞导出节奏）", "联调：做到打开 ZPPR041", null,
                list("SAP Logon", "双击 in office", "SUNJ登录(多次登录选第2项+绿勾)", "轻松访问", "生产综合报表查询", "打开ZPPR041"),
                list("启动 / 激活 SAP Logon 740", "双击连接项「in office」", "OCR 定位「用户」「口令」并粘贴账号口令（先 SUNJ）",
                        "按 Enter 提交登录", "若弹出「多次登录许可信息」：OCR 选第2项「继续此登录，但是不结束系统中其他任何登录」",
                        "再次 OCR / 像素复核确认第2项已选中（禁止第1、第3项）", "点击弹窗右下角绿色 ✔ 进入系统；若无弹窗则直接进入轻松访问",
                        "识别失败则立刻停止并截图，不乱点", "在轻松访问左侧打开「生产综合报表查询」→「ZPPR041-物料库存综合查询」",
                        "（Phase2）料号-RD / 查询研发 OPR / 去#版 / 导出 / PMC 推送 — 尚未接入"),
                "前台应用执行：会抢占本机鼠标、键盘与剪贴板。执行期间请勿使用该电脑；建议单独时段或无人值守机运行。",
                "Phase1：登录 SAP → 打开 ZPPR041（查询/导出未接）",
                "本阶段仅做到打开 ZPPR041 查询页。流程：SAP Logon 双击 in office → SUNJ 登录（若多次登录弹窗则 OCR 选第2项「不结束其他登录」并复核后点绿勾；识别失败则截图停止；仍失败再试 LIUHX）→ 轻松访问左侧「生产综合报表查询」→ ZPPR041-物料库存综合查询。步骤与截图见 docs/desktop-agent/AGENT_SAP_ZPPR041_STEPS.md。",
                now));

        insert(biz(6, "", "bom_download", "BOM下载",
                "manual", "web", "📦", true, "料号", "", false,
                null, null, null,
                list(),
                list("选中本指令", "填写料号", "点击查询 / 立即执行（接口待接入）"),
                "计划为网页执行；当前尚未接入，不可真实触发。",
                "按料号下载 BOM（接口待配置）",
                "选中本指令 → 填写料号 → 点击查询/立即执行。当前执行 API 尚未接入 poi-service，暂不可真实触发。",
                now));
    }

    private void insert(AgentBusiness b) {
        businessMapper.insert(b);
    }

    private AgentBusiness biz(int sort, String businessType, String commandCode, String name,
                              String type, String runtime, String icon, boolean needsParams,
                              String paramLabel, String commandId, boolean ready,
                              String cycle, String nextRun, String defaultParam,
                              List<String> flowChain, List<String> detailSteps,
                              String runtimeNote, String shortDesc, String description,
                              LocalDateTime now) {
        AgentBusiness b = new AgentBusiness();
        b.setSortOrder(sort);
        b.setBusinessType(businessType);
        b.setCommandCode(commandCode);
        b.setName(name);
        b.setType(type);
        b.setRuntime(runtime);
        b.setIcon(icon);
        b.setNeedsParams(needsParams);
        b.setParamLabel(paramLabel);
        b.setCommandId(commandId);
        b.setReady(ready);
        b.setCycle(cycle);
        b.setNextRun(nextRun);
        b.setDefaultParam(defaultParam);
        b.setFlowChainJson(writeList(flowChain));
        b.setDetailStepsJson(writeList(detailSteps));
        b.setRuntimeNote(runtimeNote);
        b.setShortDesc(shortDesc);
        b.setDescription(description);
        b.setEnabled(true);
        b.setCreatedAt(now);
        b.setUpdatedAt(now);
        return b;
    }

    private String writeList(List<String> items) {
        try {
            return objectMapper.writeValueAsString(items == null ? Collections.emptyList() : items);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static List<String> list(String... items) {
        List<String> l = new ArrayList<String>(Arrays.asList(items));
        return l;
    }
}