package com.pva.materialplan;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 「光学投产汇总」整包导出（对齐 {@code RD物料总需求--2026.xlsx}）的 Sheet 清单与版式常量。
 *
 * <p>Sheet 顺序与参考文件一致，跳过手工临时页（{@code Sheet1/Sheet2/Sheet3}）。</p>
 */
final class MpDemandExportSheets {

    static final String DEMAND = "光学投产汇总";
    static final String PCBA = "PCBA投产汇总";
    static final String INVENTORY = "库存";
    static final String PIC_DEMAND = "PIC需求";
    static final String PIVOT_DP2 = "透视数据-DP2";
    static final String PIVOT_DP1 = "透视数据-DP1";
    static final String BOM_DEMAND = "BOM清单&需求-DP";
    static final String ALT_GROUP = "大替代组";
    static final String PROCESS = "大制程";

    /** 导出顺序 = 参考文件的 Sheet 顺序（去掉 Sheet1/2/3）。 */
    static final List<String> ORDER = Collections.unmodifiableList(Arrays.asList(
            DEMAND, PCBA, INVENTORY, PIC_DEMAND, PIVOT_DP2, PIVOT_DP1,
            BOM_DEMAND, ALT_GROUP, PROCESS));

    /** 没有真实数据源的 Sheet（导出空表头 + 首行提示）。 */
    static final List<String> PLACEHOLDER = Collections.unmodifiableList(Arrays.asList(
            PIVOT_DP2, PIVOT_DP1));

    // ------------------------------------------------------------------ 光学投产汇总

    /**
     * 光学投产汇总固定列（第 4 行表头，A~H）。
     * <p>A 列「辅助列」是公式 {@code =B&H}（机种 + 类型），导出时用计算值。</p>
     */
    static final String[][] DEMAND_FIXED = {
            {"auxKey", "辅助列"},
            {"modelName", "机种"},
            {"projectCode", "项目号"},
            {"pm", "PM"},
            {"mc", "MC"},
            {"factory", "工厂"},
            {"pic", "PIC"},
            {"materialType", "类型"}
    };

    /** 月汇总列数（参考文件 I~U，共 13 个月）。 */
    static final int DEMAND_MONTH_COLS = 13;
    /** Total-26 / Total-27 两列（AC/AD）。 */
    static final int DEMAND_TOTAL_COLS = 2;

    /** 表头行（1-based）：参考文件第 4 行是表头。 */
    static final int DEMAND_HEADER_ROW = 4;
    /** 数据起始行（1-based）：第 5 行起。 */
    static final int DEMAND_FIRST_DATA_ROW = 5;

    // ------------------------------------------------------------------ PCBA投产汇总

    /**
     * PCBA投产汇总固定列（第 4 行表头，B~U）。
     * <p>PM / MC 由「机种」从项目清单（PVA_ProjectList）带出。</p>
     */
    static final String[][] PCBA_FIXED = {
            {"check", "校验-光学投产"},
            {"bomCheck", "辅助列 BOM清单校验"},
            {"modelName", "机种"},
            {"projectCode", "项目号"},
            {"pm", "PM"},
            {"mc", "MC"},
            {"factory", "工厂"},
            {"hasDo", "是否存在DO工单"},
            {"smtType", "SMT类型"},
            {"pcbaEvbNo", "PCBA/EVB料号"},
            {"pcbaEvbVer", "PCBA/EVB版本"},
            {"pcbaQty", "PCBA用量"},
            {"pcbNo", "PCB料号"},
            {"stockMfg", "PCBA_库存_MFG"},
            {"opoMfg", "PCBA_OPO_MFG"},
            {"stockRd", "PCBA_库存_RD"},
            {"opoRd", "PCBA_OPO_RD"},
            {"pcbStockRd", "PCB_库存_RD"},
            {"pcbOpoRd", "PCB_OPO_RD"},
            {"materialType", "类型"}
    };

    // ------------------------------------------------------------------ 库存

    /**
     * 库存固定列（第 4 行表头，B~J）。
     * <p>按料号汇总（SUM），不是逐行仓库明细。</p>
     */
    static final String[][] INVENTORY_FIXED = {
            {"bomMaterialNo", "料号"},
            {"mfgStock", "MFG-库存"},
            {"mfgPrpo", "MFG-审核中的PRPO"},
            {"mfgPo", "MFG-执行中的PO"},
            {"rdStock", "RD-总库存 多厂区"},
            {"rdPrpo", "RD-审核中的PRPO"},
            {"rdPo", "RD-执行中的PO"},
            {"prIcord", "PR-Icord审批中"},
            {"snapshotDate", "快照日期"}
    };

    // ------------------------------------------------------------------ PIC需求

    /**
     * PIC需求固定列（第 4 行表头，B~M）。
     * <p>只取光学投产里 PIC 不是「无」的行。</p>
     */
    static final String[][] PIC_DEMAND_FIXED = {
            {"projectName", "项目"},
            {"modelName", "机种"},
            {"projectCode", "项目号"},
            {"pm", "PM"},
            {"mc", "MC"},
            {"pic", "PIC"},
            {"factory", "工厂"},
            {"picUsage", "PIC 用量"},
            {"picPartNo", "PIC料号"},
            {"processStage", "制程端"},
            {"versionNo", "版本号"},
            {"materialType", "类型"}
    };

    // ------------------------------------------------------------------ BOM清单&需求-DP

    /**
     * BOM清单&amp;需求-DP 固定列（第 4 行表头，B~Z）。
     * <p>Z 列「需求用量」= Qty-BOM；AA 起是月列，按公式算出。</p>
     */
    static final String[][] BOM_DEMAND_FIXED = {
            {"auxFormula", "辅助列-公式"},
            {"projectListName", "项目清单名称"},
            {"projectGroup", "项目组"},
            {"materialType", "物料类型"},
            {"modelName", "机种"},
            {"projectCode", "项目代码"},
            {"processOrPcba", "制程端/PCBA料号"},
            {"pcbaEvbVer", "PCBA/EVB版本"},
            {"topPn", "Top PN"},
            {"parentPn", "Parent PN"},
            {"bomMaterialNo", "BOM料号"},
            {"versionRev", "版本version"},
            {"ownerName", "Owner"},
            {"partType", "Part Type"},
            {"description", "描述 Description"},
            {"qtyBom", "Qty-BOM"},
            {"scrapRate", "报废率"},
            {"supplier", "Suppier"},
            {"remark", "Remark"},
            {"altGroup", "替代组 AlternateGroup"},
            {"priority", "优先级 Priority"},
            {"materialPhase", "材料阶段Material Phase"},
            {"altGroupLargePriority", "大替代组优先级"},
            {"altGroupLarge", "大替代组"},
            {"demandUsage", "需求用量"}
    };

    // ------------------------------------------------------------------ 大替代组

    static final String[][] ALT_GROUP_FIXED = {
            {"bomMaterialNo", "BOM料号"},
            {"category", "品类"},
            {"supplier", "供应商"},
            {"altGroupLarge", "大替代组"},
            {"remark", "备注"},
            {"process", "制程端"},
            {"altGroupLargePriority", "大替代组优先级"},
            {"inventory", "库存"},
            {"gt365", ">365"},
            {"lt365", "<365"},
            {"purchaseAdvice", "采购建议下单"}
    };

    // ------------------------------------------------------------------ 大制程

    static final String[][] PROCESS_FIXED = {
            {"processOrPcba", "制程端/料号"},
            {"processStage", "制程端"},
            {"overIssue", "超领率"},
            {"projectCode", "代码"},
            {"projectName", "名称"},
            {"phase", "阶段"},
            {"pm", "PM"},
            {"tl", "TL"},
            {"pdm", "PDM"},
            {"pcbaEvbPn", "PCBA/EVB料号"},
            {"pcbaSum", "PCBA料号-SUM"},
            {"pcbaPn", "PCBA料号"}
    };

    private MpDemandExportSheets() {
    }

    static boolean isPlaceholder(String sheetName) {
        return PLACEHOLDER.contains(sheetName);
    }
}