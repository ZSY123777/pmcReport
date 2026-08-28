from __future__ import annotations

import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DESKTOP = Path(__file__).resolve().parents[2]
for p in (ROOT, DESKTOP):
    if str(p) not in sys.path:
        sys.path.insert(0, str(p))

from common.text_match import best_candidate, find_best_text, login_name_candidates, normalize_text, rank_registered_names, similarity, text_variants
from ocr.engine import find_text


class TextMatchTests(unittest.TestCase):
    def test_normalize_spacing_and_parens(self):
        self.assertEqual(normalize_text("Excel 导出"), normalize_text("Excel导出"))
        self.assertEqual(normalize_text("工单信息（苏州）"), normalize_text("工单信息(苏州)"))

    def test_icord_ocr_confusion(self):
        self.assertGreaterEqual(similarity("iCoRD", "iC0RD"), 0.9)
        self.assertGreaterEqual(similarity("iCoRD", "iCord"), 0.9)

    def test_find_text_fuzzy_ocr(self):
        elements = [
            {"text": "首页", "bbox": [0, 0, 10, 10], "confidence": 0.9},
            {"text": "iC0RD", "bbox": [20, 20, 80, 40], "confidence": 0.85},
            {"text": "设置", "bbox": [100, 0, 120, 10], "confidence": 0.9},
        ]
        hit = find_text(elements, "iCoRD")
        self.assertIsNotNone(hit)
        assert hit is not None
        self.assertEqual(hit["text"], "iC0RD")

    def test_find_text_excel_spacing(self):
        elements = [{"text": "Excel 导出", "bbox": [1, 1, 50, 20], "confidence": 0.95}]
        hit = find_best_text(elements, "Excel导出")
        self.assertIsNotNone(hit)

    def test_workorder_variants(self):
        variants = text_variants("工单信息(苏州)")
        self.assertTrue(any("（" in v or "苏州" in v for v in variants))
        matched, sim = best_candidate("工单信息(苏州)", ["生产", "工单信息（苏州）", "质量"])
        self.assertEqual(matched, "工单信息（苏州）")
        self.assertGreaterEqual(sim, 0.9)

    def test_does_not_match_unrelated(self):
        elements = [{"text": "质量管理", "bbox": [0, 0, 1, 1], "confidence": 1.0}]
        self.assertIsNone(find_text(elements, "iCoRD"))

    def test_login_name_candidates_decision_order(self):
        names = login_name_candidates("admin")
        self.assertEqual(names, ["admin"])
        self.assertNotIn("管理员", names)
        self.assertNotIn("帅金荣", names)

    def test_rank_registered_names(self):
        ranked = rank_registered_names("帅金荣", ["管理员", "存礼礼", "帅金荣", "李美好"])
        self.assertTrue(ranked)
        self.assertEqual(ranked[0][0], "帅金荣")


if __name__ == "__main__":
    unittest.main()
