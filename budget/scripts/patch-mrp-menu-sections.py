# -*- coding: utf-8 -*-
"""将一级「MRP」下的二级菜单按规划书第七章分组；不挪动投产计划/个人填写与 RD/材料库存 原入口。"""
import json
import os
import pyodbc

def item(cid, label, desc):
    return {"id": cid, "label": label, "desc": desc}

MRP_SECTIONS = [
    {
        "id": "sec_mrp_plan_input",
        "title": "计划输入",
        "items": [
            item("pvaMrpPlanInput", "MRP 投产计划输入表只读查询", "计划输入"),
        ],
    },
    {
        "id": "sec_mrp_base_data",
        "title": "基础数据",
        "items": [
            item("pvaMrpStockOpo", "库存与在途（mrp_stock_opo）只读查询", "库存与在途"),
            item("pvaMrpRouting", "制程参数（mrp_routing）只读查询", "制程参数"),
        ],
    },
    {
        "id": "sec_mrp_run",
        "title": "MRP运算",
        "items": [
            item("pvaMrpRun", "选择版本与计划期，手动执行一次运算批次", "运算触发"),
        ],
    },
    {
        "id": "sec_mrp_demand_supply",
        "title": "需求与供给",
        "items": [
            item("pvaMrpDemandGrid", "MRP 需求查询：物料 × 周桶计划矩阵，左侧固定、周桶横向滚动", "需求查询"),
            item("pvaMrpDemand", "BOM 展开后的需求明细", "需求明细"),
            item("pvaMrpSupply", "库存与在途供给明细", "供给明细"),
            item("pvaMrpNetting", "逐周滚动扣减过程", "净需求扣减"),
        ],
    },
    {
        "id": "sec_mrp_gap",
        "title": "缺口与结果",
        "items": [
            item("pvaMrpResult", "按批次查看物料周度缺口", "运算结果"),
        ],
    },
    {
        "id": "sec_mrp_suggest",
        "title": "建议与例外",
        "items": [
            item("pvaMrpException", "缺 BOM、需求逾期等例外", "例外信息"),
            item("pvaMrpPurchase", "外购件缺口的建议下单", "采购建议"),
            item("pvaMrpProduction", "自制件缺口的建议投产", "生产建议"),
        ],
    },
]

# 保留用户原来的 MRP 辅助入口（与 Word「基础数据」无关）
LEGACY_MRP_SECTION = {
    "id": "sec_custom_1793343016155",
    "title": "MRP基础数据",
    "items": [
        item(
            "rdDemandShare",
            "RD需求汇总：共享目录 xlsx，按导入日留档",
            "RD需求共享",
        ),
        item("materialStockExport", "材料库存导出", "材料库存"),
    ],
}

REMOVE_SECTION_IDS = {
    "sec_mrp_material_calc",
}

STRIP_TITLES = ("MRP物料核算", "供应匹配", "基础数据查询")


def main():
    user = os.environ.get("POI_DB_USER", "SA")
    pwd = os.environ.get("POI_DB_PASSWORD", "Pmcpassword@1")
    url = os.environ.get("POI_DB_URL")
    if url and "DRIVER=" in url:
        conn_str = url
    else:
        conn_str = (
            "DRIVER={ODBC Driver 17 for SQL Server};SERVER=10.162.122.141,1433;"
            "DATABASE=BudgetDB;UID=%s;PWD=%s;Encrypt=no;TrustServerCertificate=yes"
        ) % (user, pwd)

    conn = pyodbc.connect(conn_str)
    cur = conn.cursor()
    cur.execute("SELECT config_json FROM menu_config WHERE config_key = 'main'")
    row = cur.fetchone()
    if not row:
        raise SystemExit("no menu_config main")
    data = json.loads(row[0])
    group = None
    for g in data.get("groups") or []:
        if g.get("title") == "MRP" or g.get("id") == "custom_1793342934014":
            group = g
            break
    if not group:
        raise SystemExit("MRP group not found")
    old = group.get("sections") or []
    kept = [
        s
        for s in old
        if s.get("id") not in REMOVE_SECTION_IDS
        and s.get("title") not in STRIP_TITLES
        and s.get("id") != LEGACY_MRP_SECTION["id"]
        and s.get("title") != "MRP基础数据"
    ]
    # 历史待开发菜单 id → 正式 pageKey
    LEGACY_ITEM_ID_MAP = {"pvaMrpDemandQuery": "pvaMrpDemandGrid"}
    placed_ids = {it["id"] for sec in MRP_SECTIONS for it in sec["items"]}
    placed_ids.update(LEGACY_ITEM_ID_MAP.keys())
    placed_ids.update(it["id"] for it in LEGACY_MRP_SECTION["items"])
    # 误挂在 MRP 下的投产计划仍从 MRP 组摘掉（应留在 PC｜生产计划）
    prod_ids = {"pvaProdDemandPlan", "pvaProdDemandPlanPersonal"}
    def normalize_item(it):
        nid = LEGACY_ITEM_ID_MAP.get(it.get("id"))
        if not nid:
            return it
        repl = next(
            (x for sec in MRP_SECTIONS for x in sec["items"] if x["id"] == nid),
            None,
        )
        if not repl:
            return it
        return {"id": repl["id"], "label": repl["label"], "desc": repl["desc"]}

    for sec in MRP_SECTIONS:
        sec["items"] = [normalize_item(i) for i in sec.get("items") or []]

    def effective_id(it):
        return LEGACY_ITEM_ID_MAP.get(it.get("id"), it.get("id"))

    for s in kept:
        s["items"] = [
            normalize_item(i)
            for i in (s.get("items") or [])
            if effective_id(i) not in placed_ids and i.get("id") not in prod_ids
        ]
    kept = [s for s in kept if (s.get("items") or [])]
    group["sections"] = MRP_SECTIONS + [LEGACY_MRP_SECTION] + kept
    payload = json.dumps(data, ensure_ascii=False, separators=(",", ":"))
    cur.execute(
        "UPDATE menu_config SET config_json = ?, updated_by = ?, updated_at = GETDATE() "
        "WHERE config_key = 'main'",
        payload,
        "mrp-menu-sections",
    )
    conn.commit()
    print("MRP sections:")
    for s in group["sections"]:
        print(" -", s["title"], [i["desc"] for i in s.get("items", [])])


if __name__ == "__main__":
    main()