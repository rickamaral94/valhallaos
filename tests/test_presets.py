import copy, sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from presets import load_presets, validate
import json

ROOT = Path(__file__).resolve().parents[1]

def raw():
    return json.loads((ROOT / "config" / "presets.json").read_text(encoding="utf-8"))

class PresetsTest(unittest.TestCase):
    def test_examples_valid_botw_verified_totk_candidate(self):
        presets = {p["id"]: p for p in load_presets()}
        self.assertEqual(presets["botw-recomp"]["status"], "verified")
        self.assertEqual(presets["totk-recomp"]["status"], "candidate")
        self.assertFalse(presets["totk-recomp"]["evidence"]["measured"])

    def test_no_gain_claims_anywhere(self):
        for p in load_presets():
            self.assertIsNone(p["evidence"]["gain_claim"])

    def test_verified_without_evidence_rejected(self):
        data = raw()
        data["presets"][1]["status"] = "verified"  # TOTK sem baseline
        with self.assertRaises(AssertionError):
            validate(data)

    def test_refresh_must_fit_profile(self):
        data = raw()
        data["presets"][0]["profile"] = "eco"  # eco não tem 120 Hz
        with self.assertRaises(AssertionError):
            validate(data)

    def test_custom_turnip_requires_sha256(self):
        data = raw()
        data["presets"][0]["turnip"]["channel"] = "custom"
        with self.assertRaises(AssertionError):
            validate(data)

    def test_overlay_and_features_configs_exist(self):
        overlay = json.loads((ROOT / "config" / "overlay.json").read_text(encoding="utf-8"))
        self.assertIn("frametime_ms", overlay["modes"]["minimal"]["fields"])
        self.assertLessEqual(overlay["cost_budget"]["max_added_frametime_ms"], 0.2)
        feats = json.loads((ROOT / "config" / "system-features.json").read_text(encoding="utf-8"))
        self.assertTrue(feats["ota"]["rollback"]["automatic_on_boot_failure"])
        self.assertTrue(feats["save_backup"]["restore_test_required"])

if __name__ == "__main__":
    unittest.main()
