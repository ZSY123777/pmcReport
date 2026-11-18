#!/usr/bin/env python3
from pathlib import Path

ROOT = Path(__file__).resolve().parent
inv = (ROOT / "PvaSubmitInventory.bas").read_text(encoding="utf-8")
if inv.startswith("\ufeff"):
    inv = inv[1:]
opo = inv
opo = opo.replace('Public Const PVA_MACRO_VERSION As String = "submit-v83"', 'Public Const PVA_MACRO_VERSION As String = "submit-opo-v14"')
opo = opo.replace("PVA_Inventory", "PVA_Opo")
opo = opo.replace("/inventory-export/", "/opo-export/")
opo = opo.replace("SAP inventory page", "OPO maintenance page")
old_fk = (
    '"Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong", '
    '"Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark"'
)
new_fk = (
    '"CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo", "ProjectName", '
    '"CancelFlag", "McRemark", "PurchaseReply", "UnusedPad9", "UnusedPad10"'
)
opo = opo.replace(old_fk, new_fk)
# OPO 仅 4 个黄列 vs 快照比对（等同对隐藏表做 VLOOKUP）
opo = opo.replace(
    "Private Const SUBMIT_YELLOW_IDX_FIRST As Long = 3",
    "Private Const SUBMIT_YELLOW_IDX_FIRST As Long = 4",
)
opo = opo.replace(
    "Private Const SUBMIT_YELLOW_IDX_LAST As Long = 9",
    "Private Const SUBMIT_YELLOW_IDX_LAST As Long = 7",
)
replacements = [
    ("If cols(1) <= 0 Then", "If cols(3) <= 0 Then"),
    ("ResolveLastDataRow(cols(1))", "ResolveLastDataRow(cols(3))"),
    ("CellValue2(DATA_SHEET, r, cols(1))", "CellValue2(DATA_SHEET, r, cols(3))"),
    ("OrigText(r, 1)", "OrigText(r, 3)"),
    ("OrigText(rowIdx, 1)", "OrigText(rowIdx, 3)"),
    ('"matCol=" & CStr(colIndexCache(1))', '"matCol=" & CStr(colIndexCache(3))'),
]
for a, b in replacements:
    opo = opo.replace(a, b)
# OPO 身份键：MaterialNo=cols(3)、ProjectName=cols(4)（库存为 1/3）
opo = opo.replace(
    "    matCol = cols(1)\n\n    projCol = cols(3)",
    "    matCol = cols(3)\n\n    projCol = cols(4)",
)
(ROOT / "PvaSubmitOpo.bas").write_text(opo.replace("\n", "\r\n"), encoding="utf-8")
print("OK", ROOT / "PvaSubmitOpo.bas")
