from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

import importlib.util

from models.actions import ActionStep
from skills.out_th_export import build_out_th_export_plan, plan_out_th_export

_judge_spec = importlib.util.spec_from_file_location("step_judge", ROOT / "agent" / "step_judge.py")
_judge = importlib.util.module_from_spec(_judge_spec)
assert _judge_spec and _judge_spec.loader
_judge_spec.loader.exec_module(_judge)
_local_verdict = _judge._local_verdict


class OutThSkillTest(unittest.TestCase):
    def test_build_plan_has_export_steps(self):
        plan = build_out_th_export_plan()
        actions = [s.action for s in plan.steps]
        self.assertIn("navigate_menu", actions)
        self.assertIn("switch_tab", actions)
        self.assertIn("download_and_stage", actions)
        export_step = next(s for s in plan.steps if s.action == "download_and_stage")
        self.assertEqual(export_step.text, "开始导出")
        menu = next(s for s in plan.steps if s.action == "navigate_menu" and s.text == "外发泰国")
        self.assertEqual(menu.url, "http://10.162.122.141/outTH/")
        sidebar = next(s for s in plan.steps if s.action == "verify_screen" and "登录遮罩" in (s.description or ""))
        blocked = (sidebar.verify or {}).get("not_contains_any") or []
        self.assertIn("请输入真实姓名与密码", blocked)
        self.assertIn("已注册用户", blocked)
        self.assertNotIn("管理中心登录", blocked)
        vault = next(s for s in plan.steps if s.action == "login_if_needed" and "赖金荣" in (s.description or ""))
        self.assertEqual(vault.text, "赖金荣")
        self.assertEqual(vault.credential_id, "OUTTH_PAGE_PASSWORD")
        export_menu = next(s for s in plan.steps if s.action == "click_text" and s.text == "导出")
        self.assertNotIn("扩展", export_menu.text or "")
        self.assertIsNone(next((s for s in plan.steps if s.name == "扩展"), None))

    def test_match_instruction(self):
        plan = plan_out_th_export("打开外发泰国页面，扩展导出，开始导出")
        self.assertIsNotNone(plan)

    def test_ignore_unrelated(self):
        self.assertIsNone(plan_out_th_export("打开 SAP 查询销售数据"))

    def test_login_miss_passes_when_ledger_visible(self):
        step = ActionStep(action="login_if_needed", description="管理中心登录", text="赖金荣")
        verdict = _local_verdict(step, "login form not found", "外发泰国 单号 物料操作")
        self.assertTrue(verdict["satisfied"])

    def test_extend_click_miss_does_not_fail(self):
        step = ActionStep(action="navigate_menu", name="扩展", text="导出", description="展开扩展")
        verdict = _local_verdict(step, "text not clickable: 扩展 (None)", "")
        self.assertTrue(verdict["satisfied"])


if __name__ == "__main__":
    unittest.main()
