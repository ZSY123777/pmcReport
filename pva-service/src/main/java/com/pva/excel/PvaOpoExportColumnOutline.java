package com.pva.excel;

import org.apache.poi.ss.usermodel.Sheet;

import java.util.List;

/** OPO 明细导出列折叠。每组最后一列保持可见并放折叠按钮。 */
public final class PvaOpoExportColumnOutline {

    private static final String[][] COLLAPSED_GROUPS = {
            {"工厂", "类别"},
            {"物料分类", "项目组"},
            {"PDM", "项目"},
            {"供应商代码", "采购订单数量"},
            {"计量单位", "未清数量"},
            {"净价", "创建人员名称"},
            {"PR行项目号", "PR申请人"},
            {"PR创建人", "价值-本月"},
            {"是否策略", "PM"},
            {"品类", "总需求 TOP1 项目（6个月）"},
    };

    private PvaOpoExportColumnOutline() {
    }

    public static void apply(Sheet sheet, List<String> headers) {
        PvaInventoryExportColumnOutline.applyGroups(sheet, headers, COLLAPSED_GROUPS);
    }
}
