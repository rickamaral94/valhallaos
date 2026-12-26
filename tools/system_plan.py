#!/usr/bin/env python3
"""Dry-run das políticas de sistema Valhalla OS. Não escreve no aparelho.

Suspensão, cache de shader, backup de saves e OTA/rollback como funções
puras e testáveis; a implementação Android/ROM consome as mesmas regras.
"""
import argparse, hashlib, json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def load_features(path=ROOT / "config" / "system-features.json"):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def suspend_decision(game, suspended_count, memory_pressure=False):
    """game: dict com suspend.mode/max_suspended e flags online_anticheat."""
    mode = game.get("suspend", {}).get("mode", "disabled")
    if mode == "disabled" or game.get("online_anticheat"):
        return {"action": "close_normally", "reasons": ["suspensão desabilitada ou anti-cheat/online"]}
    if suspended_count >= game["suspend"].get("max_suspended", 1):
        return {"action": "ask_close_suspended",
                "reasons": ["limite de suspensos atingido; nunca matar sem avisar"]}
    if memory_pressure:
        return {"action": "backup_then_ask",
                "reasons": ["pressão de memória: backup de save antes de qualquer fechamento"]}
    return {"action": "freeze", "reasons": ["suspender sem matar; retomar é o caminho normal"]}


def shader_cache_key(game_id, turnip_sha256, resolution_scale_percent, driver_version):
    raw = f"{game_id}|{turnip_sha256 or 'system'}|{resolution_scale_percent}|{driver_version}"
    return hashlib.sha256(raw.encode()).hexdigest()[:16]


def backup_rotation(existing_versions, keep):
    """Retorna quais versões manter/apagar (mais novas primeiro na entrada)."""
    keep = max(0, keep)
    return {"keep": existing_versions[:keep], "delete": existing_versions[keep:]}


def ota_decision(boot_ok, hours_since_update, crash_count, backup_verified):
    if not backup_verified:
        return {"action": "block_update", "reasons": ["sem backup de saves verificado, sem OTA"]}
    if not boot_ok:
        return {"action": "rollback_previous_slot", "reasons": ["falha de boot: voltar ao slot anterior"]}
    if crash_count >= 3 and hours_since_update < 24:
        return {"action": "offer_rollback", "reasons": ["crashes repetidos nas primeiras 24h"]}
    if hours_since_update >= 24 and crash_count == 0:
        return {"action": "promote_slot", "reasons": ["24h limpas: slot novo vira o bom conhecido"]}
    return {"action": "observe", "reasons": ["manter slot anterior disponível"]}


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--demo", action="store_true")
    a = ap.parse_args()
    if a.demo:
        print(json.dumps({
            "suspend_botw": suspend_decision({"suspend": {"mode": "freeze", "max_suspended": 1}}, 0),
            "shader_key_botw": shader_cache_key("botw-recomp", None, 80, "valhalla-19.2"),
            "backup_rotation": backup_rotation([f"v{i}" for i in range(12, 0, -1)], 10),
            "ota_boot_fail": ota_decision(False, 0, 0, True),
            "ota_no_backup": ota_decision(True, 0, 0, False),
        }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
