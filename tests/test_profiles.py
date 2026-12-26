import sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from profile_plan import decide, load_config, load_profiles, oc_stage

class ProfilesTest(unittest.TestCase):
    def test_profiles_valid_and_monotonic(self):
        p = load_profiles()
        self.assertEqual(p["overclock"]["cpu_cap_percent_of_stock"], 105)
        self.assertTrue(p["overclock"]["requires_charging"])

    def test_overclock_allowed_inside_gates(self):
        d = decide("overclock", battery=80, temp_c=70, charging=True)
        self.assertEqual((d["action"], d["effective"]), ("allow", "overclock"))

    def test_overclock_blocked_without_charger_or_optin(self):
        self.assertEqual(decide("overclock", 80, 70, False)["action"], "blocked")
        self.assertEqual(decide("overclock", 80, 70, True, opt_in=False)["action"], "blocked")

    def test_thermal_hard_and_abort(self):
        self.assertEqual(decide("overclock", 80, 83, True)["effective"], "performance")
        d = decide("overclock", 80, 86, True)
        self.assertEqual((d["action"], d["effective"]), ("thermal_abort", "balanced"))

    def test_battery_and_sensor_fallback(self):
        self.assertEqual(decide("performance", 10, 60, False)["effective"], "balanced")
        self.assertEqual(decide("overclock", 80, 60, True, sensor_ok=False)["effective"], "balanced")

    def test_emergency_never_raises_eco(self):
        self.assertEqual(decide("eco", 80, 82, False)["effective"], "eco")
        self.assertEqual(decide("eco", 80, 50, False, sensor_ok=False)["effective"], "eco")

    def test_exact_stock_and_oc_ceiling_clocks(self):
        cfg = load_config()
        stock = cfg["silicon"]["stock_clocks_mhz"]
        self.assertEqual((stock["cpu_prime_cortex_x3"], stock["gpu_adreno_740"]), (3200, 680))
        stages = cfg["silicon"]["overclock_v1"]["stages"]
        self.assertEqual([(x["cpu_prime_mhz"], x["gpu_mhz"]) for x in stages],
                         [(3200,680),(3240,692),(3280,704),(3320,712),(3360,719)])
        self.assertEqual(cfg["silicon"]["overclock_v1"]["voltage_policy"], "stock_no_overvolt_v1")
        self.assertAlmostEqual(stages[-1]["cpu_delta_percent"], 5.0)
        self.assertAlmostEqual(stages[-1]["gpu_delta_percent"], 5.74)

    def test_oc_stage_gates_and_soft_step_down(self):
        d = decide("overclock", 80, 65, True, stage="oc4-max")
        self.assertEqual(d["clocks_mhz"], {"cpu_prime": 3360, "gpu": 719})
        # entrada quente demais bloqueia mesmo abaixo do limite suave
        self.assertEqual(decide("overclock", 80, 75, True, stage="oc2")["action"], "blocked")
        # já rodando, limite suave desce um estágio
        d = decide("overclock", 80, 79, True, stage="oc3", minutes=10)
        self.assertEqual(d["stage"]["id"], "oc2")
        self.assertEqual(oc_stage("oc1")[1]["gpu_mhz"], 692)

    def test_frontend_mock_exists(self):
        html = (Path(__file__).resolve().parents[1] / "frontend" / "index.html").read_text(encoding="utf-8")
        for text in ["VALHALLA OS", "Continuar jogando", "Overclock",
                     "Preset verificado", "Overlay", "Suspender", "rollback", "3.360/719", "sem overvolt"]:
            self.assertIn(text, html)

if __name__ == "__main__":
    unittest.main()
