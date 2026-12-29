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
        self.assertEqual([p["performance"][c] for c in CEILINGS], [3187200, 2803200, 2016000, 680])
        self.assertEqual([p["ultra"][c] for c in CEILINGS], [3187200, 2803200, 2016000, 692])

    def test_ultra_allowed_inside_gates(self):
        d = ultra(temp_c=88)
        self.assertEqual((d["action"], d["effective"], d["gpu_max_mhz"]), ("allow", "ultra", 692))

    def test_ultra_gates_fall_back_to_performance(self):
        for kw in ({"opt_in": False}, {"battery": 19}):
            d = ultra(**kw)
            self.assertEqual((d["action"], d["effective"], d["gpu_max_mhz"]),
                             ("blocked", "performance", 680), kw)

    def test_ultra_runs_on_battery(self):
        self.assertEqual(ultra(charging=False, battery=20)["effective"], "ultra")

    def test_heat_steps(self):
        """Measured on the Portal: Balanced's ceilings from 90 °C on, Eco's from 94."""
        for step, want in ((1, [2726400, 2323200, 1785600]), (2, [1977600, 1651200, 1344000])):
            d = ultra(cpu_step=step, minutes=5)
            self.assertEqual([d[c] for c in CEILINGS], want + [692])
            self.assertEqual((d["effective"], d["fan_percent"]), ("ultra", 100))
        self.assertEqual(decide("balanced", 80, 60, cpu_step=1)["cpu_performance_max_khz"], 2054400)
        self.assertEqual(ultra(cpu_plan=2, cpu_step=1)["cpu_prime_max_khz"], 2342400)
        self.assertEqual(ultra(gpu_hot=True)["gpu_max_mhz"], 550)

    def test_plans_belong_to_ultra(self):
        self.assertEqual([ultra(cpu_plan=n)["cpu_prime_max_khz"] for n in range(5)],
                         [3187200, 2841600, 2726400, 1977600, 3187200])
        self.assertEqual(decide("performance", 80, 60, cpu_plan=3)["cpu_prime_max_khz"], 3187200)

    def test_ultra_on_the_stock_kernel(self):
        d = ultra(gpu_top=680)
        self.assertEqual((d["effective"], d["gpu_max_mhz"]), ("ultra", 680))

    def test_battery_and_sensor_fallback(self):
        self.assertEqual(decide("performance", 10, 60)["effective"], "balanced")
        self.assertEqual(ultra(sensor_ok=False)["effective"], "balanced")

    def test_emergency_never_raises_eco(self):
        self.assertEqual(decide("eco", 80, 95, cpu_step=2)["effective"], "eco")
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
                     "Preset verificado", "Overlay", "Suspender", "rollback", "692 MHz"]:
            self.assertIn(text, html)

if __name__ == "__main__":
    unittest.main()
