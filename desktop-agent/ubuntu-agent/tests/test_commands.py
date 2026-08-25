from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from db.store import SqliteCommandStore
from models.actions import TaskRecord, TaskStatus
from models.commands import BusinessType, build_instruction
from task.manager import TaskManager


class BuildInstructionTest(unittest.TestCase):
    def test_portal_default_instruction(self):
        text = build_instruction(BusinessType.PORTAL_ICORD, None, {})
        self.assertIn("portal.innolight.com", text)

    def test_out_th_default_instruction(self):
        text = build_instruction(BusinessType.OUT_TH_EXPORT, None, {})
        self.assertIn("外发泰国", text)
        self.assertIn("iCoRD", text)

    def test_baidu_requires_query(self):
        with self.assertRaises(ValueError):
            build_instruction(BusinessType.BAIDU_SEARCH, None, {})

    def test_baidu_from_params(self):
        text = build_instruction(BusinessType.BAIDU_SEARCH, None, {"query": "中际旭创"})
        self.assertIn("中际旭创", text)


class CommandStoreTest(unittest.TestCase):
    def setUp(self) -> None:
        self.store = SqliteCommandStore(db_path=":memory:")

    def tearDown(self) -> None:
        self.store.close()

    def test_upsert_and_query_status(self):
        task = TaskRecord(
            taskId="CMD-001",
            instruction="测试指令",
            businessType=BusinessType.PORTAL_ICORD.value,
            status=TaskStatus.EXECUTING,
        )
        self.store.upsert_task(
            task,
            business_type=BusinessType.PORTAL_ICORD,
            source="feishu_miaoda",
            external_ref="REC-001",
        )
        self.store.append_event("CMD-001", {"timestamp": "2026-01-01 10:00:00", "type": "log", "message": "开始"})
        status = self.store.get_status("CMD-001")
        assert status is not None
        self.assertEqual(status.commandId, "CMD-001")
        self.assertEqual(status.businessType, BusinessType.PORTAL_ICORD)
        self.assertEqual(status.externalRef, "REC-001")
        self.assertEqual(len(status.recentEvents), 1)


class TaskManagerPersistTest(unittest.TestCase):
    def setUp(self) -> None:
        self.store = SqliteCommandStore(db_path=":memory:")
        self.manager = TaskManager(store=self.store)

    def tearDown(self) -> None:
        self.store.close()

    def test_create_persists_to_db(self):
        task = self.manager.create(
            "打开 iPortal 导出工单",
            "CMD-002",
            business_type=BusinessType.PORTAL_ICORD,
            source="feishu_miaoda",
        )
        status = self.store.get_status(task.taskId)
        assert status is not None
        self.assertEqual(status.status, TaskStatus.CREATED)
        self.assertEqual(status.businessType, BusinessType.PORTAL_ICORD)


if __name__ == "__main__":
    unittest.main()
