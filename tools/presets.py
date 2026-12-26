#!/usr/bin/env python3
"""Valida presets verificados Valhalla OS. Dry-run: não escreve no aparelho.

Regras duras:
- status=verified exige evidência medida (device+data+método);
- gain_claim é sempre null: ganho só nasce de A/B comparável registrado;
- refresh precisa caber nas opções do perfil; overclock nunca é preset padrão
  silencioso (exige opt-in do perfil e carregador, via profile_plan.decide).
"""
import argparse, json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from profile_plan import load_profiles  # noqa: E402

STATUSES = {"verified", "candidate", "unverified", "rejected"}
SOURCES = {"port", "emulator", "android", "pc-layer"}
SHA256 = re.compile(r"^[0-9a-f]{64}$")


def load_presets(path=ROOT / "config" / "presets.json"):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    validate(data)
    return data["presets"]


def validate(data):
    assert data.get("version") == 1, "version deve ser 1"
    presets = data.get("presets") or []
    assert presets, "sem presets"
    profiles = load_profiles()
    ids = set()
    for p in presets:
        assert re.fullmatch(r"[a-z0-9][a-z0-9-]*", p["id"]), f"id inválido: {p['id']}"
        assert p["id"] not in ids, f"id duplicado: {p['id']}"
        ids.add(p["id"])
        assert p["status"] in STATUSES, p["id"]
        assert p["source"] in SOURCES, p["id"]
        assert p["profile"] in profiles, p["id"]
        assert p["refresh_hz"] in profiles[p["profile"]]["refresh_hz_options"], (
            f"{p['id']}: refresh {p['refresh_hz']} fora das opções do perfil {p['profile']}")
        if p["frame_cap_fps"] is not None:
            assert 20 <= p["frame_cap_fps"] <= p["refresh_hz"], f"{p['id']}: frame cap > refresh"
        assert 50 <= p["resolution_scale_percent"] <= 100, p["id"]
        sha = p["turnip"].get("sha256")
        assert sha is None or SHA256.fullmatch(sha), f"{p['id']}: sha256 Turnip inválido"
        if p["turnip"]["channel"] == "custom":
            assert sha, f"{p['id']}: Turnip custom exige sha256 (rollback identificável)"
        assert p["overlay"] in {"off", "minimal", "full"}, p["id"]
        sc = p["shader_cache"]
        assert 0 <= sc["max_mb"] <= 8192, p["id"]
        if sc["prewarm"] == "verified-only":
            assert p["status"] == "verified", f"{p['id']}: prewarm verified-only sem verified"
        assert 0 <= p["suspend"]["max_suspended"] <= 3, p["id"]
        assert 0 <= p["save_backup"]["keep_versions"] <= 30, p["id"]
        ev = p["evidence"]
        assert ev["gain_claim"] is None, f"{p['id']}: gain_claim proibido sem A/B registrado"
        if p["status"] == "verified":
            assert ev["measured"] and ev["device"] and ev["date"] and ev["method"], (
                f"{p['id']}: verified exige evidência medida (device/data/método)")
        if p["profile"] == "overclock":
            assert p["status"] != "verified" or ev["measured"], p["id"]
    return True


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("cmd", choices=["validate", "list", "show"])
    ap.add_argument("preset_id", nargs="?")
    a = ap.parse_args()
    presets = load_presets()
    if a.cmd == "validate":
        print(f"OK: {len(presets)} presets válidos")
    elif a.cmd == "list":
        for p in presets:
            print(f"{p['id']:<14} {p['status']:<11} {p['profile']:<12} "
                  f"{p['refresh_hz']}Hz res{p['resolution_scale_percent']}%  {p['title']}")
    else:
        match = [p for p in presets if p["id"] == a.preset_id]
        if not match:
            raise SystemExit(f"preset não encontrado: {a.preset_id}")
        print(json.dumps(match[0], ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
