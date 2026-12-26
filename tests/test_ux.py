import itertools, sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import ux_plan as ux

class UxTest(unittest.TestCase):
    def test_config(self): self.assertEqual(ux.validate_config(), [])
    def test_seals(self):
        self.assertEqual(ux.compatibility("verified", True)["seal"], "verified")
        self.assertEqual(ux.compatibility("verified", False)["seal"], "candidate")
        self.assertEqual(ux.compatibility("candidate", False, crashes=3)["seal"], "broken")
        self.assertIsNone(ux.compatibility("verified", True)["gain_claim"])
    def test_library(self):
        e=[{"id":"1","title":"Crônicas","source":"android","last_played_ts":1},
           {"id":"1","title":"dup","source":"android"},
           {"id":"2","title":"BOTW","source":"port","favorite":True}]
        self.assertEqual([x["title"] for x in ux.unify_library(e)], ["BOTW","Crônicas"])
        self.assertEqual(len(ux.unify_library(e, "cronicas")), 1)
    def test_suspend_never_silent_kill(self):
        for state,event in itertools.product(["running","suspended","closed"],
                ["suspend","resume","memory_pressure","close_confirmed"]):
            r=ux.suspend_transition(state,event,memory_pressure=True)
            self.assertNotIn("kill", r["action"])
    def test_saves_pinned_kept(self):
        v=[{"id":f"v{i}","checksum_ok":i%2==0,"pinned":i==11} for i in range(12)]
        p=ux.save_backup_plan(v,10); self.assertIn("v11",p["keep"]); self.assertTrue(p["restore_test_required"])
    def test_light_never_freezes_game(self):
        for online in (True,False):
            p=ux.light_system_plan(online=online)
            self.assertIn("foreground_game",p["never_freeze"])
            self.assertNotIn("foreground_game",p["defer_during_game"])
    def test_ota_gates(self):
        self.assertEqual(ux.ota_plan(backup_verified=False)["action"],"block")
        self.assertEqual(ux.ota_plan(backup_verified=True,battery=10)["action"],"block")
        self.assertEqual(ux.ota_plan(backup_verified=True,boot_ok=False)["action"],"rollback_previous_slot")
        self.assertEqual(ux.ota_plan(backup_verified=True,hours=25)["action"],"promote_slot")
    def test_controls(self):
        self.assertTrue(ux.control_plan("xbox")["ok"])
        self.assertFalse(ux.control_plan("xbox",macro_steps=99)["ok"])
        self.assertFalse(ux.control_plan("switch",macro_steps=2,online_anticheat=True)["ok"])
        self.assertEqual(ux.control_plan("switch")["labels"]["east"],"A")
    def test_diagnose_plain(self):
        d=ux.diagnose(temp_c=90,driver_crashes=1,storage_free_gb=1)
        self.assertGreaterEqual(len(d),3)
        self.assertEqual(ux.diagnose()[0]["title"],"Tudo certo")
    def test_stress_matrix(self):
        n=0
        for status,ev,cr,temp,batt in itertools.product(
                ["verified","candidate","unknown"],[True,False],[0,1,3,9],
                range(40,96,5),range(0,101,10)):
            c=ux.compatibility(status,ev,crashes=cr); assert c["seal"] in ux.load_ux()["compatibility"]["seals"]
            assert ux.diagnose(temp_c=temp,battery=batt); n+=1
        self.assertGreater(n,1000)
if __name__=="__main__": unittest.main()
