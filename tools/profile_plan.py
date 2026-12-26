#!/usr/bin/env python3
"""Dry-run dos modos de energia Valhalla OS. Não escreve no aparelho.

Espelha supervisor/src/policy.cpp; supervisor/tests/test_parity.py compara os
dois. Só o supervisor tem memória entre decisões (resfriamento e sessão).
"""
import argparse, json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ORDER = ["eco", "balanced", "performance", "ultra"]
CEILINGS = ("cpu_prime_max_khz", "cpu_performance_max_khz", "gpu_max_mhz")


def load_config(path=ROOT / "config" / "profiles.json"):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def load_profiles(path=ROOT / "config" / "profiles.json"):
    data = load_config(path)
    profiles, silicon = data["profiles"], data["silicon"]
    stock = silicon["stock_max"]
    assert list(profiles) == ORDER, "modos faltando, desconhecidos ou fora de ordem"
    last = None
    for name, p in profiles.items():
        ceilings = [p[c] for c in CEILINGS]
        assert last is None or all(a >= b for a, b in zip(ceilings, last)), name
        last = ceilings
        assert p["thermal_soft_c"] < p["thermal_hard_c"] <= p["thermal_abort_c"]
        assert p["default_refresh_hz"] in p["refresh_hz_options"]
        assert set(p["refresh_hz_options"]) <= set(silicon["refresh_hz_panel"]), name
        assert p["fan_curve"] == sorted(p["fan_curve"]) and p["fan_curve"][-1][1] == 100
    top = [stock["cpu_prime_khz"], stock["cpu_performance_khz"]]
    perf, ultra = profiles["performance"], profiles["ultra"]
    assert [perf[c] for c in CEILINGS] == top + [stock["gpu_mhz"]], "performance = topo do chip"
    assert [ultra[c] for c in CEILINGS] == top + [silicon["gpu_overclock"]["gpu_mhz"]], (
        "ultra = performance + overclock só na GPU")
    assert ultra["requires_charging"] and ultra["requires_explicit_opt_in"]
    return profiles


def fan_percent(profile, temp_c):
    fan = profile["fan_curve"][0][1]
    for t, pct in profile["fan_curve"]:
        if temp_c >= t:
            fan = pct
    return fan


def decide(profile, battery, temp_c, charging=False, sensor_ok=True, opt_in=False,
           minutes=0, refresh_hz=None):
    profiles = load_profiles()
    if profile not in profiles:
        raise ValueError(f"modo desconhecido: {profile}")
    req, running = profiles[profile], minutes > 0

    def result(effective, action, reason, fan=None):
        p = profiles[effective]
        hz = p["default_refresh_hz"]
        reasons = [reason] if reason else []
        if refresh_hz in p["refresh_hz_options"]:
            hz = refresh_hz
        elif refresh_hz is not None:
            reasons.append(f"{refresh_hz} Hz fora das opções do modo; usando {hz} Hz")
            action = "downgrade" if action == "allow" else action
        return {"requested": profile, "effective": effective, "label": p["label"],
                "action": action, "reasons": reasons or ["dentro dos gates"],
                **{c: p[c] for c in CEILINGS},
                "fan_percent": fan_percent(p, temp_c) if fan is None else fan,
                "refresh_hz": hz}

    # Emergência nunca sobe o teto: Balanceado, ou o próprio modo se já for menor.
    safe = ORDER[min(ORDER.index(profile), ORDER.index("balanced"))]
    if not sensor_ok:
        return result(safe, "fallback", "sensor térmico inválido/ausente", 100)
    if temp_c >= req["thermal_abort_c"]:
        return result(safe, "thermal_abort", f"{temp_c}°C >= abort {req['thermal_abort_c']}°C", 100)

    if profile == "ultra":
        leave = "rollback" if running else "blocked"
        if not opt_in:
            return result("performance", "blocked", "Ultra exige confirmação por jogo")
        if not charging:
            return result("performance", leave, "Ultra exige carregador conectado")
        if battery < req["min_battery_percent"]:
            return result("performance", leave, f"bateria {battery}% < {req['min_battery_percent']}%")
        if not running and temp_c > req["max_start_temp_c"]:
            return result("performance", "blocked", f"Ultra só inicia com <= {req['max_start_temp_c']}°C")
        if temp_c >= req["thermal_soft_c"]:
            return result("performance", "rollback",
                          f"{temp_c}°C >= {req['thermal_soft_c']}°C; GPU volta ao original")
        return result("ultra", "allow", None)

    if battery < req["min_battery_percent"]:
        lower = ORDER[max(0, ORDER.index(profile) - 1)]
        return result(lower, "battery_downgrade", f"bateria {battery}% < {req['min_battery_percent']}%")
    if temp_c >= req["thermal_hard_c"]:
        return result(profile, "downgrade", f"{temp_c}°C >= limite duro {req['thermal_hard_c']}°C")
    if temp_c >= req["thermal_soft_c"]:
        return result(profile, "allow", f"{temp_c}°C >= limite suave {req['thermal_soft_c']}°C")
    return result(profile, "allow", None)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--profile", choices=ORDER, required=True)
    ap.add_argument("--battery", type=int, required=True)
    ap.add_argument("--temp-c", type=float, required=True)
    ap.add_argument("--charging", action="store_true")
    ap.add_argument("--opt-in", action="store_true")
    ap.add_argument("--sensor-broken", action="store_true")
    ap.add_argument("--minutes", type=float, default=0)
    ap.add_argument("--refresh-hz", type=int)
    a = ap.parse_args()
    print(json.dumps(decide(a.profile, a.battery, a.temp_c, a.charging, not a.sensor_broken,
                            a.opt_in, a.minutes, a.refresh_hz), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
