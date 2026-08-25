from __future__ import annotations

import unittest
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from security.idempotency import IdempotencyStore
from security.guard import SafetyError, assert_allowed_app


class IdempotencyTest(unittest.TestCase):
    def test_replay(self):
        store = IdempotencyStore()
        store.put("ACTION-001", {"success": True, "x": 1})
        replay = store.get("ACTION-001")
        self.assertTrue(replay["idempotentReplay"])
        self.assertEqual(replay["x"], 1)

    def test_missing(self):
        store = IdempotencyStore()
        self.assertIsNone(store.get("ACTION-404"))


class SafetyTest(unittest.TestCase):
    def test_block_shell(self):
        with self.assertRaises(SafetyError):
            assert_allowed_app("cmd")


if __name__ == "__main__":
    unittest.main()
