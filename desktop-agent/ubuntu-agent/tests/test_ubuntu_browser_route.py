from __future__ import annotations

import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from client.maa_rpa_client import use_maa_engine


class MfaRouteTest(unittest.TestCase):
    def test_windows_uses_mfa(self) -> None:
        for business_type in ("out_th_export", "wms_flux_material_stock", "wms_material_stock"):
            self.assertTrue(use_maa_engine(business_type, "Windows"), business_type)

    def test_ubuntu_does_not_call_maa(self) -> None:
        for business_type in ("out_th_export", "wms_flux_material_stock", "wms_material_stock"):
            self.assertFalse(use_maa_engine(business_type, "Linux"), business_type)

    def test_other_business_stays_off_mfa(self) -> None:
        self.assertFalse(use_maa_engine("portal_icord", "Windows"))
        self.assertFalse(use_maa_engine("sap_zppr041", "Linux"))
