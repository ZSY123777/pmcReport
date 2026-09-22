package com.pva.bottleneck;

import java.util.function.Function;

/** 需求汇总固定列：按表头关键字识别，不绑定固定列号。 */
enum DemandSummaryFixedField {

    AUX_FORMULA("AuxFormula", "辅助列", "辅助列-公式", false, f -> f.colAuxFormula),
    PROJECT_LIST_NAME("ProjectListName", "项目清单", "项目清单名称", false, f -> f.colProjectListName),
    PROJECT_GROUP("ProjectGroup", "项目组", "项目组", false, f -> f.colProjectGroup),
    MATERIAL_TYPE("MaterialType", "物料类型", "物料类型", false, f -> f.colMaterialType),
    MODEL_NAME("ModelName", "机种", "机种", false, f -> f.colModelName),
    PROJECT_CODE("ProjectCode", "项目代码", "项目代码", false, f -> f.colProjectCode),
    PROCESS_OR_PCBA("ProcessOrPcba", "制程端", "制程端/PCBA料号", false, f -> f.colProcessOrPcba),
    PCBA_EVB_VER("PcbaEvbVer", "PCBA/EVB", "PCBA/EVB版本", false, f -> f.colPcbaEvbVer),
    TOP_PN("TopPn", "Top PN", "Top PN", false, f -> f.colTopPn),
    PARENT_PN("ParentPn", "Parent PN", "Parent PN", false, f -> f.colParentPn),
    BOM_MATERIAL_NO("BomMaterialNo", "BOM料号", "BOM料号", false, f -> f.colBomMaterialNo),
    VERSION_REV("VersionRev", "版本version", "版本version", false, f -> f.colVersionRev),
    OWNER_NAME("OwnerName", "Owner", "Owner", false, f -> f.colOwnerName),
    PART_TYPE("PartType", "Part Type", "Part Type", false, f -> f.colPartType),
    DESCRIPTION("Description", "描述", "描述\nDescription", false, f -> f.colDescription),
    QTY_BOM("QtyBom", "Qty-BOM", "Qty-BOM", true, f -> f.colQtyBom),
    SCRAP_RATE("ScrapRate", "报废率", "报废率", false, f -> f.colScrapRate),
    SUPPLIER("Supplier", "Suppier", "Suppier", false, f -> f.colSupplier),
    REMARK("Remark", "Remark", "Remark", false, f -> f.colRemark),
    ALT_GROUP("AltGroup", "替代组", "替代组\nAlternateGroup", false, f -> f.colAltGroup),
    PRIORITY("Priority", "优先级", "优先级\nPriority", false, f -> f.colPriority),
    MATERIAL_PHASE("MaterialPhase", "材料阶段", "材料阶段Material Phase", false, f -> f.colMaterialPhase),
    ALT_GROUP_LARGE_PRIORITY("AltGroupLargePriority", "大替代组优先级", "大替代组优先级", false,
            f -> f.colAltGroupLargePriority),
    ALT_GROUP_LARGE("AltGroupLarge", "大替代组", "大替代组", false, f -> f.colAltGroupLarge),
    DEMAND_USAGE("DemandUsage", "需求用量", "需求用量", true, f -> f.colDemandUsage);

    final String dbKey;
    private final String matchToken;
    final String defaultHeader;
    final boolean qty;
    private final Function<DemandSummaryFixedLayout, Integer> colGetter;

    DemandSummaryFixedField(String dbKey, String matchToken, String defaultHeader, boolean qty,
                            Function<DemandSummaryFixedLayout, Integer> colGetter) {
        this.dbKey = dbKey;
        this.matchToken = matchToken;
        this.defaultHeader = defaultHeader;
        this.qty = qty;
        this.colGetter = colGetter;
    }

    int colOf(DemandSummaryFixedLayout layout) {
        Integer col = colGetter.apply(layout);
        return col == null ? 0 : col;
    }

    static DemandSummaryFixedField match(String normalizedLabel) {
        if (normalizedLabel == null || normalizedLabel.isEmpty()) {
            return null;
        }
        for (DemandSummaryFixedField field : values()) {
            if (field.matches(normalizedLabel)) {
                return field;
            }
        }
        return null;
    }

    private boolean matches(String label) {
        if ("大替代组".equals(matchToken)) {
            return label.equals("大替代组");
        }
        if ("优先级".equals(matchToken)) {
            return label.equals("优先级") || label.contains("Priority") && !label.contains("大替代组优先级");
        }
        if ("替代组".equals(matchToken)) {
            return label.contains("AlternateGroup")
                    || (label.contains("替代组") && !label.contains("大替代"));
        }
        if ("版本version".equals(matchToken)) {
            return label.contains("版本version") || label.equals("版本");
        }
        return label.contains(matchToken);
    }
}
