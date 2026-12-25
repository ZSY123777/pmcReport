# -*- coding: utf-8 -*-
"""BOM 与计划匹配、真实用量 —— 与前端 `mrpRulesGuide.js` 口径一致，改逻辑须两边同步。"""

from __future__ import annotations

import re
from typing import Optional

from .readers import BomLink

# 计划「客户」常见为三位机种代码；非三位或描述性客户在 BOM 机种列可能不存在
_THREE_DIGIT = re.compile(r"^\d{3}$")


def normalize_customer(code: str) -> str:
    return (code or "").strip()


def customer_in_bom_scope(customer: str) -> bool:
    """三位代码类客户应在 BOM 机种列有对应行；其它客户可能只在计划输入体现。"""
    c = normalize_customer(customer)
    if not c:
        return False
    return bool(_THREE_DIGIT.match(c))


def bom_matches_context(
    link: BomLink,
    *,
    project_code: str,
    customer: str = "",
    process_end_part: str = "",
) -> bool:
    """BOM 行是否与计划/制程上下文匹配。

    - 项目代码必须一致。
    - BOM「机种」= 计划「客户」：BOM 机种为空视为项目通用；非空则须与 customer 一致。
    - BOM「制程端/PCBA料号」= 制程参数该行「制程端/PCBA料号」：BOM 为空不限制；非空须一致。
    """
    if link.project_code != project_code:
        return False
    cust = normalize_customer(customer)
    bom_cust = normalize_customer(link.machine_model)
    if bom_cust and cust and bom_cust != cust:
        return False
    pcba = (process_end_part or "").strip()
    bom_pcba = (link.pcba_part_no or "").strip()
    if bom_pcba and pcba and bom_pcba != pcba:
        return False
    return True


def real_usage_qty(link: BomLink) -> float:
    """真实用量（不含报废率倍率，报废在展开层另乘 1+报废率）。

    - 替代组为空 → Qty-BOM
    - 替代组非空且优先级 = 1 → Qty-BOM
    - 替代组非空且优先级 > 1（或未填）→ 0
    """
    alt = (link.alt_group or "").strip()
    if not alt:
        return float(link.qty_bom or 0)
    pri = link.alt_priority
    if pri is not None and pri <= 1:
        return float(link.qty_bom or 0)
    return 0.0


def demand_syncs_with_pcba_lead_time(delivery_days: Optional[int]) -> bool:
    """True 表示应用「无提前期 → 与制程端/PCBA 同步」口径（不交期提前需求周）。"""
    return delivery_days is None or delivery_days <= 0