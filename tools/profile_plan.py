#!/usr/bin/env python3
"""Dry-run da política de perfis Valhalla OS. Não escreve no aparelho."""
import argparse, json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ORDER = ["eco", "balanced", "performance", "overclock"]

def load_config(path=ROOT / "config" / "profiles.json"):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    silicon = data["silicon"]
    stock = silicon["stock_clocks_mhz"]
    assert stock["cpu_prime_cortex_x3"] == 3200 and stock["gpu_adreno_740"] == 680
    ocv1 = silicon["overclock_v1"]
    assert ocv1["voltage_policy"] == "stock_no_overvolt_v1"
    stages = ocv1["stages"]
    assert [x["cpu_prime_mhz"] for x in stages] == [3200, 3240, 3280, 3320, 3360]
    assert [x["gpu_mhz"] for x in stages] == [680, 692, 704, 712, 719]
    for x in stages:
        assert abs(x["cpu_delta_percent"] - (x["cpu_prime_mhz"]/3200-1)*100) < 0.01
        assert abs(x["gpu_delta_percent"] - (x["gpu_mhz"]/680-1)*100) < 0.01
    assert ocv1["ceiling"]["cpu_prime_mhz"] == 3360
    assert ocv1["ceiling"]["gpu_mhz"] == 719
    return data

def load_profiles(path=ROOT / "config" / "profiles.json"):
    data = load_config(path)
    profiles = data["profiles"]
    assert set(profiles) == set(ORDER), "perfis faltando ou desconhecidos"
    last_cpu = last_gpu = -1
    for name in ORDER:
        p = profiles[name]
        assert p["cpu_cap_percent_of_stock"] >= last_cpu
        assert p["gpu_cap_percent_of_stock"] >= last_gpu
        last_cpu, last_gpu = p["cpu_cap_percent_of_stock"], p["gpu_cap_percent_of_stock"]
        assert p["thermal_soft_c"] < p["thermal_hard_c"] <= p["thermal_abort_c"] + 1
        assert p["default_refresh_hz"] in p["refresh_hz_options"]
        curve = p["fan_curve"]
        assert curve == sorted(curve) and curve[-1][1] == 100
    oc = profiles["overclock"]
    assert oc["requires_charging"] and oc["requires_explicit_opt_in"]
    assert "no_overvolt" in oc["voltage_policy"]
    assert (oc["cpu_prime_cap_mhz"], oc["gpu_cap_mhz"]) == (3360, 719)
    perf = profiles["performance"]
    assert (perf["cpu_prime_cap_mhz"], perf["gpu_cap_mhz"]) == (3200, 680)
    return profiles

def oc_stage(stage_id):
    stages = load_config()["silicon"]["overclock_v1"]["stages"]
    for i, stage in enumerate(stages):
        if stage["id"] == stage_id:
            return i, stage
    raise ValueError(f"estágio OC desconhecido: {stage_id}")

def decide(profile, battery, temp_c, charging, sensor_ok=True, opt_in=True, stage="oc1", minutes=0):
    profiles = load_profiles()
    if profile not in profiles:
        raise ValueError(f"perfil desconhecido: {profile}")
    p = profiles[profile]
    stage_index, stage_data = oc_stage(stage)
    reasons = []
    effective = profile
    # Emergência nunca sobe o teto: Balanceado, ou o próprio perfil se já for menor.
    safe = ORDER[min(ORDER.index(profile), ORDER.index("balanced"))]
    if not sensor_ok:
        return {"requested": profile, "effective": safe, "action": "fallback",
                "reasons": ["sensor térmico inválido/ausente"]}
    if temp_c >= p["thermal_abort_c"]:
        return {"requested": profile, "effective": safe, "action": "thermal_abort",
                "reasons": [f"{temp_c}°C >= abort {p['thermal_abort_c']}°C; fan 100% até esfriar"]}
    if temp_c >= p["thermal_hard_c"] and ORDER.index(profile) > ORDER.index("performance"):
        effective, reasons = "performance", [f"{temp_c}°C >= limite duro {p['thermal_hard_c']}°C"]
    elif temp_c >= p["thermal_soft_c"]:
        if profile == "overclock" and stage_index > 0:
            stage_index -= 1
            stage_data = load_config()["silicon"]["overclock_v1"]["stages"][stage_index]
            reasons.append(f"{temp_c}°C >= limite suave {p['thermal_soft_c']}°C; descer para {stage_data['id']}")
        else:
            reasons.append(f"{temp_c}°C >= limite suave {p['thermal_soft_c']}°C; monitorar/reduzir")
    if profile == "overclock":
        if not opt_in:
            return {"requested": profile, "effective": "performance", "action": "blocked",
                    "reasons": ["overclock exige opt-in explícito"]}
        if not charging:
            return {"requested": profile, "effective": "performance", "action": "blocked",
                    "reasons": ["overclock exige carregador; desconectar = rollback stock imediato"]}
        if minutes == 0 and temp_c > p["max_start_temp_c"]:
            return {"requested": profile, "effective": "performance", "action": "blocked",
                    "reasons": [f"início OC exige <= {p['max_start_temp_c']}°C após pré-resfriamento fan 100% por {p['fan_precool_seconds']}s"]}
    if battery < p["min_battery_percent"]:
        idx = max(0, ORDER.index(effective) - 1)
        return {"requested": profile, "effective": ORDER[idx], "action": "battery_downgrade",
                "reasons": [f"bateria {battery}% < mínimo {p['min_battery_percent']}%"]}
    result = {"requested": profile, "effective": effective,
            "action": "downgrade" if effective != profile or (profile == "overclock" and stage_data["id"] != stage) else "allow",
            "reasons": reasons or ["dentro dos gates"],
            "plan": profiles[effective]}
    if profile == "overclock":
        result["stage"] = stage_data
        result["clocks_mhz"] = {"cpu_prime": stage_data["cpu_prime_mhz"], "gpu": stage_data["gpu_mhz"]}
        result["voltage_policy"] = "stock_no_overvolt_v1"
    return result

def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--profile", choices=ORDER, required=True)
    ap.add_argument("--battery", type=int, required=True)
    ap.add_argument("--temp-c", type=float, required=True)
    ap.add_argument("--charging", action="store_true")
    ap.add_argument("--no-opt-in", action="store_true")
    ap.add_argument("--sensor-broken", action="store_true")
    ap.add_argument("--stage", default="oc1", choices=["oc0-stock","oc1","oc2","oc3","oc4-max"])
    ap.add_argument("--minutes", type=float, default=0)
    a = ap.parse_args()
    print(json.dumps(decide(a.profile, a.battery, a.temp_c, a.charging,
                            sensor_ok=not a.sensor_broken, opt_in=not a.no_opt_in,
                            stage=a.stage, minutes=a.minutes),
                     ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
