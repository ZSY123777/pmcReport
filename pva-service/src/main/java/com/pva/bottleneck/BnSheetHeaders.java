package com.pva.bottleneck;

/**
 * 瓶颈明细 9 张原始表表头文案（与标准瓶颈表一致，写死在代码中）。
 */
public final class BnSheetHeaders {

    public static final String[] ALT_GROUP = {
            "BOM料号", "品类", "供应商", "大替代组", "备注"
    };

    public static final String[] PROD_PLAN_FIXED = {
            "项目辅助", "备注", "SHEET 名称（最长31字符）", "工厂", "机种", "制程端"
    };

    public static final String PROD_PLAN_GROUP = "精准分配";

    public static final String BOM_SUB_HEADER = "Innolight P/N";

    public static final String[] BOM_LIST = {
            "机种", "项目代码", "制程端/PCBA料号", "PCBA/EVB版本", "Top PN", "Parent PN", "料号",
            "Rev.", "Owner", "Part Type", "Description", "Qty", "报废率", "Suppier", "Remark",
            "AlternateGroup", "Priority", "Material Phase", "COC Item", "BMType", "是否DO", "组号"
    };

    public static final String[] MATERIAL_MASTER = {
            "创建日期", "物料号", "版次", "物料描述（短文本）", "采购组描述", "MRP控制者名称", "制造商",
            "基本单位", "评估范围", "最小起订量", "最小包装量", "交货时间", "收货处理时间", "物料组",
            "一级品类", "二级品类", "三级品类", "物料属性描述", "装配报废率", "厂内自制", "工厂状态",
            "价格控制", "L/T"
    };

    public static final String RD_GROUP = "精准分配";

    public static final String RD_SIX_MONTH = "六个月总需求";

    public static final String RD_TOTAL_DEMAND = "总需求";

    public static final String[] RD_DEMAND_FIXED = {
            "机种", "项目代码", "制程端/PCBA料号", "PCBA/EVB版本", "Top PN", "Parent PN", "BOM料号",
            "版本version", "Owner", "Part Type", "描述\nDescription", "Qty-BOM", "报废率", "Suppier",
            "Remark", "替代组\nAlternateGroup", "优先级\nPriority", "材料阶段Material Phase", "大替代组"
    };

    public static final String[] INVENTORY = {
            "工厂", "物料号", "版次", "物料描述", "机种", "库位", "库位描述", "MES质检库存", "库存数量",
            "预留数量", "库存汇总", "在外订单-公司间", "审核中的PRPO", "RD OPR", "执行中的PO", "单价",
            "已发货数量", "在途数量", "SO未清", "线边", "地点", "OPO汇总", "辅助列"
    };

    public static final String[] INVENTORY_BLOCK = {
            "工厂", "入库时间", "料号", "版本", "条码", "库位", "短描述", "数量", "供应商代码", "供应商名称",
            "批次", "来料日期", "strLocation", "dt_Validity", "原厂", "原厂名称", "MFRPN", "料号MPN", "是否禁用"
    };

    public static final String ARRIVAL_MATERIAL = "料号";

    public static final String[] LOCATION_OWNER = {
            "工厂", "库位", "仓储地点描述", "辅助列", "部门", "仓别归属\n厂区"
    };

    private BnSheetHeaders() {
    }
}
