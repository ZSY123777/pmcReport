from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

import importlib.util

_spec = importlib.util.spec_from_file_location("step_log", ROOT / "agent" / "step_log.py")
assert _spec and _spec.loader
step_log = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(step_log)
next_step_message = step_log.next_step_message
result_messages = step_log.result_messages

from models.actions import ActionStep


class StepLogTest(unittest.TestCase):
    def test_next_step(self):
        step = ActionStep(action="click_text", text="iCoRD", description="点击 iCoRD 入口")
        msg = next_step_message(step, 7, 16)
        self.assertIn("下一步 [7/16]", msg)
        self.assertIn("iCoRD", msg)

    def test_login_logs(self):
        step = ActionStep(action="login_if_needed", text="jinrong.lai", credential_id="IPORTAL_PASSWORD")
        lines = result_messages(
            step,
            {
                "skipped": False,
                "logs": [
                    "检测到登录页，准备登录",
                    "模拟键盘输入账号：jinrong.lai",
                    "模拟键盘输入密码：******（凭证 IPORTAL_PASSWORD）",
                ],
            },
        )
        self.assertTrue(any("账号" in line for line in lines))
        self.assertTrue(any("******" in line for line in lines))

    def test_click_logs(self):
        step = ActionStep(action="click_text", text="iCoRD")
        lines = result_messages(
            step,
            {"logs": ["在页面上找到了「iCoRD」", "模拟鼠标点击「iCoRD」"], "newTab": True, "title": "ICORD"},
        )
        self.assertEqual(len(lines), 3)


if __name__ == "__main__":
    unittest.main()
