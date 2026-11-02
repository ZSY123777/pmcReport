from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from config.report_db import load_report_mssql_config
from config.settings import settings as app_settings


class ReportDbConfigTest(unittest.TestCase):
    def test_load_from_report_dev_yml(self):
        here = Path(__file__).resolve()
        nested = here.parents[3]
        sibling = nested / "report"
        report_root = nested if (nested / "poi-service").is_dir() else sibling
        yml = report_root / "poi-service" / "src" / "main" / "resources" / "application-dev.yml"
        if not yml.is_file():
            self.skipTest("report 项目不在同级或上级目录")

        old_root = app_settings.report_root
        old_profile = app_settings.report_profile
        old_host = app_settings.mssql_host
        app_settings.report_root = str(report_root)
        app_settings.report_profile = "dev"
        app_settings.mssql_host = ""
        try:
            cfg = load_report_mssql_config("dev")
        finally:
            app_settings.report_root = old_root
            app_settings.report_profile = old_profile
            app_settings.mssql_host = old_host

        self.assertEqual(cfg.database, "BudgetDB")
        self.assertEqual(cfg.port, 1433)
        self.assertTrue(cfg.host)
        self.assertNotIn("${", cfg.username)
        self.assertEqual(cfg.username, "SA")


if __name__ == "__main__":
    unittest.main()
