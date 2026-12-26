import sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from system_plan import backup_rotation, ota_decision, shader_cache_key, suspend_decision

GAME = {"suspend": {"mode": "freeze", "max_suspended": 1}}

class SystemPlanTest(unittest.TestCase):
    def test_suspend_freeze_and_limits(self):
        self.assertEqual(suspend_decision(GAME, 0)["action"], "freeze")
        self.assertEqual(suspend_decision(GAME, 1)["action"], "ask_close_suspended")
        self.assertEqual(suspend_decision({**GAME, "online_anticheat": True}, 0)["action"],
                         "close_normally")
        self.assertEqual(suspend_decision(GAME, 0, memory_pressure=True)["action"],
                         "backup_then_ask")

    def test_shader_key_changes_with_driver_and_resolution(self):
        a = shader_cache_key("botw-recomp", None, 80, "valhalla-19.2")
        self.assertNotEqual(a, shader_cache_key("botw-recomp", None, 100, "valhalla-19.2"))
        self.assertNotEqual(a, shader_cache_key("botw-recomp", "a" * 64, 80, "valhalla-19.2"))
        self.assertEqual(a, shader_cache_key("botw-recomp", None, 80, "valhalla-19.2"))

    def test_backup_rotation_keeps_newest(self):
        r = backup_rotation(["v12", "v11", "v10", "v9"], 2)
        self.assertEqual(r, {"keep": ["v12", "v11"], "delete": ["v10", "v9"]})

    def test_ota_gates_and_rollback(self):
        self.assertEqual(ota_decision(True, 0, 0, False)["action"], "block_update")
        self.assertEqual(ota_decision(False, 0, 0, True)["action"], "rollback_previous_slot")
        self.assertEqual(ota_decision(True, 2, 3, True)["action"], "offer_rollback")
        self.assertEqual(ota_decision(True, 25, 0, True)["action"], "promote_slot")
        self.assertEqual(ota_decision(True, 2, 0, True)["action"], "observe")

if __name__ == "__main__":
    unittest.main()
