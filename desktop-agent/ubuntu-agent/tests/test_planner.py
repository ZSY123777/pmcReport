from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from skills.baidu_search import plan_baidu_search
from models.actions import TaskStatus


class BaiduSkillTest(unittest.TestCase):
    def test_parse_quoted_query(self):
        plan = plan_baidu_search('打开Chrome，进入百度，搜索“中际旭创”')
        self.assertIsNotNone(plan)
        self.assertTrue(any(s.action == "open_url" for s in plan.steps))
        typed = next(s for s in plan.steps if s.action == "type")
        self.assertEqual(typed.text, "中际旭创")

    def test_ignore_unrelated(self):
        self.assertIsNone(plan_baidu_search("打开 SAP 导出昨天销售数据"))


class StatusTest(unittest.TestCase):
    def test_status_names(self):
        names = {s.value for s in TaskStatus}
        self.assertIn("HUMAN_REQUIRED", names)
        self.assertIn("SUCCESS", names)


if __name__ == "__main__":
    unittest.main()
