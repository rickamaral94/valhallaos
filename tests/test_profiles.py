import sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from profile_plan import CEILINGS, ORDER, decide, load_profiles


def ultra(**kw):
    args = dict(battery=80, temp_c=65, charging=True, opt_in=True)
    args.update(kw)
    return decide("ultra", **args)


class ProfilesTest(unittest.TestCase):
    def test_four_modes(self):
        p = load_profiles()
        self.assertEqual([p[m]["label"] for m in ORDER],
                         ["Econômico", "Balanceado", "Performance", "Ultra Performance"])
        self.assertEqual([p["performance"][c] for c in CEILINGS], [3187200, 2803200, 680])
        self.assertEqual([p["ultra"][c] for c in CEILINGS], [3187200, 2803200, 719])

    def test_ultra_allowed_inside_gates(self):
        d = ultra(temp_c=70)
        self.assertEqual((d["action"], d["effective"], d["gpu_max_mhz"]), ("allow", "ultra", 719))

    def test_ultra_gates_fall_back_to_performance(self):
        for kw in ({"opt_in": False}, {"battery": 39}, {"temp_c": 71}):
            d = ultra(**kw)
            self.assertEqual((d["action"], d["effective"], d["gpu_max_mhz"]),
                             ("blocked", "performance", 680), kw)

    def test_ultra_runs_on_battery(self):
        self.assertEqual(ultra(charging=False, battery=40)["effective"], "ultra")

    def test_ultra_heat(self):
        self.assertEqual(ultra(temp_c=77, minutes=5)["effective"], "ultra")
        d = ultra(temp_c=78, minutes=5)
        self.assertEqual((d["action"], d["effective"]), ("rollback", "performance"))
        d = ultra(temp_c=85, minutes=5)
        self.assertEqual((d["action"], d["effective"], d["fan_percent"]),
                         ("thermal_abort", "balanced", 100))

    def test_battery_and_sensor_fallback(self):
        self.assertEqual(decide("performance", 10, 60)["effective"], "balanced")
        self.assertEqual(ultra(sensor_ok=False)["effective"], "balanced")

    def test_emergency_never_raises_eco(self):
        self.assertEqual(decide("eco", 80, 82)["effective"], "eco")
        self.assertEqual(decide("eco", 80, 50, sensor_ok=False)["effective"], "eco")

    def test_refresh_only_what_the_panel_has(self):
        self.assertEqual(decide("performance", 80, 50, refresh_hz=90)["refresh_hz"], 90)
        # The Portal's panel stops at 120 Hz.
        self.assertEqual(decide("performance", 80, 50, refresh_hz=165)["refresh_hz"], 120)
        d = decide("balanced", 80, 50, refresh_hz=40)
        self.assertEqual((d["refresh_hz"], d["action"]), (60, "downgrade"))

    def test_frontend_mock_exists(self):
        html = (Path(__file__).resolve().parents[1] / "frontend" / "index.html").read_text(encoding="utf-8")
        for text in ["VALHALLA OS", "Continuar jogando", "Econômico", "Ultra Performance",
                     "Preset verificado", "Overlay", "Suspender", "rollback", "719 MHz"]:
            self.assertIn(text, html)

if __name__ == "__main__":
    unittest.main()
