import copy, json, subprocess, sys, tempfile, unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "kernel"))
from opp_patch import (CEILING_MHZ, STAGES, ValidationError, apply_blockers,
                       generate_stage, load_inventory, validate_inventory,
                       validate_stage_pair)

EXAMPLE = ROOT / "kernel" / "examples" / "opp_inventory.example.json"


def measured_inventory():
    """Inventário sintético 'medido' só para teste (valores de formato)."""
    inv = load_inventory(EXAMPLE)
    inv["provenance"] = {"kind": "measured_readonly",
                         "source": "fixture de teste"}
    return inv


class KernelOppTest(unittest.TestCase):
    def test_stages_exact_and_ceiling(self):
        self.assertEqual(
            [(s["cpu_prime"], s["gpu"]) for s in STAGES.values()],
            [(3240, 692), (3280, 704), (3320, 712), (3360, 719)])
        self.assertEqual(CEILING_MHZ, {"cpu_prime": 3360, "gpu": 719})

    def test_stage_pair_rejects_above_ceiling_and_off_stage(self):
        for pair in [(3400, 719), (3360, 720), (3240, 704), (3200, 680)]:
            with self.assertRaises(ValidationError, msg=str(pair)):
                validate_stage_pair(*pair)
        self.assertTrue(validate_stage_pair(3360, 719))

    def test_example_valid_but_draft_and_not_measured(self):
        inv = load_inventory(EXAMPLE)
        summary = validate_inventory(inv)
        self.assertTrue(apply_blockers(summary))  # exemplo => DRAFT
        with self.assertRaises(ValidationError):
            validate_inventory(inv, require_measured=True)
        out = generate_stage(inv, "oc4-max")
        self.assertFalse(out["_manifest"]["apply_ready"])
        dtsi = out["valhallaos-odin2portal-opp-oc4-max.dtsi"]
        self.assertIn("DRAFT", dtsi)
        self.assertIn("opp-hz = /bits/ 64 <3360000000>", dtsi)
        self.assertIn("qcom,gpu-freq = <719000000>", dtsi)

    def test_generated_voltage_inherited_from_stock_max(self):
        inv = measured_inventory()
        for stage_id, stage in STAGES.items():
            out = generate_stage(inv, stage_id, require_measured=True)
            manifest = out["_manifest"]
            self.assertTrue(manifest["apply_ready"], manifest["blockers"])
            self.assertEqual(manifest["clocks_mhz"],
                             {"cpu_prime": stage["cpu_prime"],
                              "gpu": stage["gpu"]})
            # Sem overvolt: voltagem herdada == voltagem do stock máximo.
            self.assertEqual(manifest["inherited_voltage"]["cpu_prime"],
                             {"voltage_uv": 1000000})
            self.assertEqual(manifest["inherited_voltage"]["gpu"],
                             {"corner_rank": 7})
            dtsi = out[f"valhallaos-odin2portal-opp-{stage_id}.dtsi"]
            self.assertIn("opp-microvolt = <1000000>;", dtsi)
            self.assertNotIn("{{", dtsi)
            config = out[f"valhallaos-opp-{stage_id}.config"]
            self.assertIn("stock_no_overvolt_v1", config)
            patch = out[f"valhallaos-opp-{stage_id}.patch"]
            self.assertIn(f"valhallaos-odin2portal-opp-{stage_id}.dtsi", patch)

    def test_rejects_overvolt_inventory(self):
        inv = measured_inventory()
        inv["domains"]["cpu_prime"]["opps"].append(
            {"mhz": 3360, "voltage_uv": 1050000})  # > stock máximo
        with self.assertRaises(ValidationError) as ctx:
            validate_inventory(inv)
        self.assertTrue(any("OVERVOLT" in e for e in ctx.exception.errors))

    def test_rejects_clock_above_ceiling_in_inventory(self):
        inv = measured_inventory()
        inv["domains"]["gpu"]["opps"].append({"mhz": 740, "corner_rank": 7})
        with self.assertRaises(ValidationError) as ctx:
            validate_inventory(inv)
        self.assertTrue(any("acima do teto" in e for e in ctx.exception.errors))

    def test_rejects_other_cluster_overclock(self):
        inv = measured_inventory()
        inv["domains"]["cpu_performance"]["opps"].append(
            {"mhz": 2900, "voltage_uv": 950000})
        with self.assertRaises(ValidationError):
            validate_inventory(inv)

    def test_rejects_missing_stock_wrong_bin_and_placeholder(self):
        inv = measured_inventory()
        inv["domains"]["cpu_prime"]["opps"] = inv["domains"]["cpu_prime"]["opps"][:-1]
        with self.assertRaises(ValidationError):
            validate_inventory(inv)
        inv = measured_inventory()
        inv["domains"]["gpu"]["stock_max_mhz"] = 719  # bin de outro aparelho
        with self.assertRaises(ValidationError):
            validate_inventory(inv)
        inv = measured_inventory()
        inv["domains"]["gpu"]["dts_label"] = "TODO_gpu_label"
        with self.assertRaises(ValidationError):
            validate_inventory(inv)

    def test_rejects_nonmonotonic_and_missing_voltage(self):
        inv = measured_inventory()
        inv["domains"]["cpu_prime"]["opps"][1]["voltage_uv"] = 700000
        with self.assertRaises(ValidationError):
            validate_inventory(inv)
        inv = measured_inventory()
        del inv["domains"]["gpu"]["opps"][0]["corner_rank"]
        with self.assertRaises(ValidationError):
            validate_inventory(inv)

    def test_missing_gpu_bus_is_blocker_not_silent(self):
        inv = measured_inventory()
        del inv["domains"]["gpu"]["stock_top_bus"]
        out = generate_stage(inv, "oc1")
        self.assertFalse(out["_manifest"]["apply_ready"])
        self.assertTrue(any("stock_top_bus" in b
                            for b in out["_manifest"]["blockers"]))
        self.assertIn("BLOQUEIO", out["valhallaos-odin2portal-opp-oc1.dtsi"])

    def test_unknown_stage_rejected(self):
        with self.assertRaises(ValidationError):
            generate_stage(measured_inventory(), "oc5")

    def test_templates_exist_and_commented(self):
        for name in ("valhallaos-opp-overlay.dtsi.in", "valhallaos-opp.config.in"):
            text = (ROOT / "kernel" / "templates" / name).read_text()
            self.assertIn("SEM OVERVOLT" if name.endswith(".in") and
                          "dtsi" in name else "sem overvolt", text)
            self.assertIn("{{STAGE_ID}}", text)

    def test_cli_validate_and_generate_all_stages(self):
        with tempfile.TemporaryDirectory() as tmp:
            r = subprocess.run(
                [sys.executable, str(ROOT / "kernel" / "opp_patch.py"),
                 "validate", str(EXAMPLE)],
                capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertTrue(json.loads(r.stdout)["apply_blockers"])
            r = subprocess.run(
                [sys.executable, str(ROOT / "kernel" / "opp_patch.py"),
                 "generate", str(EXAMPLE), "--stage", "all",
                 "--out-dir", tmp],
                capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            for stage_id in STAGES:
                files = sorted(p.name for p in (Path(tmp) / stage_id).iterdir())
                self.assertEqual(len(files), 4, files)
            # Recusa sobrescrever sem --force e recusa exemplo como medido.
            r = subprocess.run(
                [sys.executable, str(ROOT / "kernel" / "opp_patch.py"),
                 "generate", str(EXAMPLE), "--stage", "oc1",
                 "--out-dir", tmp], capture_output=True, text=True)
            self.assertEqual(r.returncode, 2)
            r = subprocess.run(
                [sys.executable, str(ROOT / "kernel" / "opp_patch.py"),
                 "validate", str(EXAMPLE), "--require-measured"],
                capture_output=True, text=True)
            self.assertEqual(r.returncode, 2)


if __name__ == "__main__":
    unittest.main()
