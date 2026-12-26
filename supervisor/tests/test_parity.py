#!/usr/bin/env python3
"""Supervisor C++ x config/profiles.json + tools/profile_plan.py.

Uso: test_parity.py <binário valhalla-supervisor>. Só simulação.
"""
import itertools, json, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
from profile_plan import ORDER, decide, load_profiles  # noqa: E402

BIN = sys.argv[1]
SAME = ("effective", "action", "cpu_prime_max_khz", "cpu_performance_max_khz",
        "gpu_max_mhz", "fan_percent", "refresh_hz")


def compare(case):
    mode, temp, battery, charging, opt_in, sensor, minutes, hz = case
    cmd = [BIN, "simulate", "--profile", mode, "--temp-c", str(temp), "--battery", str(battery),
           "--minutes", str(minutes), "--refresh-hz", str(hz)]
    cmd += ["--charging"] * charging + ["--opt-in"] * opt_in + ["--sensor-broken"] * (not sensor)
    cpp = json.loads(subprocess.run(cmd, capture_output=True, text=True).stdout)
    py = decide(mode, battery, temp, charging, sensor, opt_in, minutes, hz)
    return [(case, k, py[k], cpp[k]) for k in SAME if py[k] != cpp[k]]


config = load_profiles()
out = subprocess.run([BIN, "profiles"], capture_output=True, text=True, check=True).stdout
modes = {m["profile"]: m for m in map(json.loads, out.splitlines())}
assert list(modes) == ORDER
diffs = [(name, k, config[name][k], v) for name, m in modes.items()
         for k, v in m.items() if k != "profile" and config[name][k] != v]

cases = list(itertools.product(ORDER, (60, 70, 71, 78, 82, 84, 85, 86), (4, 15, 39, 40),
                               (False, True), (True,), (True,), (0, 5), (60, 165)))
cases += [("ultra", 60, 80, True, False, True, 0, 120)]
cases += [(m, 60, 80, True, True, False, 0, 60) for m in ORDER]
with ThreadPoolExecutor(4) as pool:
    for d in pool.map(compare, cases):
        diffs += d
for d in diffs[:10]:
    print("DIVERGE (caso, campo, config/python, c++):", d)
print(f"{len(cases)} cenários, {len(diffs)} divergências")
sys.exit(bool(diffs))
