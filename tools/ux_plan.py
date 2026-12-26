#!/usr/bin/env python3
"""Lógica UX Valhalla OS (dry-run): compatibilidade, biblioteca, suspensão,
saves, sistema leve, OTA, controles e ajuda. Não escreve no aparelho."""
import argparse, json, unicodedata
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
FALLBACK = ["preset", "turnip_rollback", "resolution_80", "balanced_profile",
            "shader_cache_rebuild", "system_driver"]

def load_ux(path=ROOT / "config" / "ux.json"):
    return json.loads(Path(path).read_text(encoding="utf-8"))

def validate_config(cfg=None):
    cfg = cfg or load_ux(); errs = []
    for k in ("compatibility","library","suspend","save_backup","light_system","ota","controls","help"):
        if k not in cfg: errs.append(f"missing {k}")
    if cfg.get("compatibility",{}).get("fallback_chain") != FALLBACK: errs.append("fallback chain changed")
    if cfg.get("suspend",{}).get("never_kill_without_warning") is not True: errs.append("suspend must never kill silently")
    if cfg.get("ota",{}).get("requires_backup_verified") is not True: errs.append("OTA requires verified backup")
    if cfg.get("controls",{}).get("macro",{}).get("max_steps",99) > 16: errs.append("macro too long")
    return errs

def compatibility(preset_status="unknown", evidence_measured=False, crashes=0, driver_ok=True):
    """Selo honesto + próximo fallback seguro. Nunca promete ganho."""
    if crashes >= 3 or not driver_ok:
        seal = "broken"
    elif preset_status == "verified" and evidence_measured:
        seal = "verified"
    elif preset_status in ("verified", "candidate"):
        seal = "candidate"  # verified sem evidência rebaixa
    else:
        seal = "unknown"
    step = {"verified": None, "candidate": "measure_60s_fixed_camera",
            "unknown": "apply_safe_default_preset", "broken": "turnip_rollback"}[seal]
    return {"seal": seal, "next_step": step, "fallback_chain": list(FALLBACK),
            "gain_claim": None, "never": ["delete_save", "overvolt"]}

def _norm(s): return "".join(c for c in unicodedata.normalize("NFKD", s or "") if not unicodedata.combining(c)).lower()

def unify_library(entries, query=""):
    """Dedupe por id/pacote, busca sem acento, continuar jogando primeiro."""
    seen, out = set(), []
    for e in entries:
        key = e.get("package") or e.get("id") or _norm(e.get("title"))
        if key in seen: continue
        seen.add(key); out.append(e)
    q = _norm(query)
    if q: out = [e for e in out if q in _norm(e.get("title")) or q in _norm(e.get("source"))]
    return sorted(out, key=lambda e: (not e.get("favorite", False),
                                      -(e.get("last_played_ts") or 0), _norm(e.get("title"))))

def suspend_transition(state, event, online_anticheat=False, memory_pressure=False):
    """Máquina de estados: nunca mata sem avisar; backup antes de fechar."""
    if event == "suspend":
        if online_anticheat: return {"state": "running", "action": "close_normally", "warn_user": True}
        if state == "suspended": return {"state": "suspended", "action": "ask_close_suspended", "warn_user": True}
        return {"state": "suspended", "action": "freeze_and_backup_save", "warn_user": False}
    if event == "resume" and state == "suspended":
        return {"state": "running", "action": "resume_where_left", "warn_user": False}
    if event == "memory_pressure" and state == "suspended":
        return {"state": "suspended", "action": "backup_then_ask_close", "warn_user": True}
    if event == "close_confirmed":
        return {"state": "closed", "action": "backup_save_then_close", "warn_user": False}
    return {"state": state, "action": "none", "warn_user": False}

def save_backup_plan(versions, keep=10):
    """versions: [{id, pinned?, checksum_ok}] mais novas primeiro."""
    keep = max(1, keep); kept, delete = [], []
    for v in versions:
        if v.get("pinned") or len(kept) < keep: kept.append(v["id"])
        else: delete.append(v["id"])
    restorable = [v["id"] for v in versions if v.get("checksum_ok")]
    return {"keep": kept, "delete": delete, "restorable": restorable,
            "restore_test_required": True}

def light_system_plan(profile="performance", online=False):
    freeze = ["indexing", "thumbnail_scan", "app_updates", "cloud_sync"]
    never = ["foreground_game", "system_critical", "input", "audio"] + (["network"] if online else [])
    return {"boot": "straight_to_frontend", "boot_target_seconds": 20,
            "defer_during_game": freeze, "never_freeze": never,
            "background_cpu_budget_percent": 5 if profile != "eco" else 3}

def ota_plan(channel="stable", backup_verified=False, battery=100, charging=False,
             boot_ok=True, hours=0, crashes=0):
    if channel not in ("stable", "beta"): return {"action": "block", "reason": "canal inválido"}
    if not backup_verified: return {"action": "block", "reason": "sem backup de saves verificado, sem OTA"}
    if battery < 50 and not charging: return {"action": "block", "reason": "bateria abaixo de 50% e sem carregador"}
    if not boot_ok: return {"action": "rollback_previous_slot", "reason": "falha de boot"}
    if crashes >= 3 and hours < 24: return {"action": "offer_rollback", "reason": "crashes repetidos em 24h"}
    if hours >= 24 and crashes == 0: return {"action": "promote_slot", "reason": "24h limpas"}
    return {"action": "install_or_observe", "reason": "slot anterior mantido"}

LAYOUTS = {"xbox": {"south":"A","east":"B","west":"X","north":"Y"},
           "switch": {"south":"B","east":"A","west":"Y","north":"X"},
           "positional": {"south":"sul","east":"leste","west":"oeste","north":"norte"}}
def control_plan(layout="xbox", macro_steps=0, macro_ms=0, online_anticheat=False,
                 deadzone_percent=8):
    errs = []
    if layout not in LAYOUTS: errs.append("layout inválido")
    if macro_steps > 16 or macro_ms > 3000: errs.append("macro longa demais")
    if online_anticheat and macro_steps: errs.append("macro desligada em jogo online/anti-cheat")
    if not 0 <= deadzone_percent <= 30: errs.append("deadzone fora de 0–30%")
    return {"ok": not errs, "errors": errs, "labels": LAYOUTS.get(layout),
            "calibration": "guiada: centro, extremos, gatilhos"}

def diagnose(temp_c=60, battery=80, storage_free_gb=50, stutter=False,
             fps=40, frame_cap=40, driver_crashes=0, backup_age_days=0, update_pending=False):
    """Ajuda em linguagem simples, uma ação por vez, por prioridade."""
    out = []
    if temp_c >= 82: out.append(("Está quente demais", "Saia do modo Ultra e deixe esfriar; o console volta ao perfil seguro sozinho."))
    elif temp_c >= 75: out.append(("Esquentando", "Use o perfil Balanceado ou ligue a ventoinha no modo forte."))
    if driver_crashes: out.append(("O jogo fechou", "Volte ao driver anterior com um toque; seu save não é apagado."))
    if storage_free_gb < 5: out.append(("Pouco espaço", "Libere espaço ou mova jogos para o cartão SD."))
    if battery < 20: out.append(("Bateria baixa", "Conecte o carregador ou use o modo Econômico."))
    if stutter: out.append(("Travadinhas", "Deixe o cache do jogo terminar de preparar ou baixe a resolução interna para 80%."))
    if frame_cap and fps < frame_cap * 0.85: out.append(("Abaixo do alvo", "Experimente o preset verificado ou o perfil Performance."))
    if backup_age_days > 7: out.append(("Save sem backup recente", "Faça backup agora; leva segundos."))
    if update_pending: out.append(("Atualização pronta", "Atualize com backup feito; se der problema, volta sozinho."))
    return [{"title": t, "action": a} for t, a in out] or \
           [{"title": "Tudo certo", "action": "Nada para ajustar. Bom jogo!"}]

def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("cmd", choices=["validate", "demo"], nargs="?", default="demo")
    a = ap.parse_args()
    if a.cmd == "validate":
        errs = validate_config(); print("ux: OK" if not errs else "\n".join(errs)); raise SystemExit(1 if errs else 0)
    print(json.dumps({"compatibility_botw": compatibility("verified", True),
        "compatibility_broken": compatibility("candidate", False, crashes=3),
        "library": [e["title"] for e in unify_library(
            [{"id":"1","title":"Crônicas da Maré","source":"android","last_played_ts":3},
             {"id":"2","title":"Breath of the Wild","source":"port","favorite":True,"last_played_ts":2}], "cronicas")],
        "suspend": suspend_transition("running", "suspend"),
        "saves": save_backup_plan([{"id":f"v{i}","checksum_ok":True} for i in range(12)], 10),
        "light": light_system_plan(online=True), "ota": ota_plan(backup_verified=True, battery=80),
        "controls": control_plan("switch", macro_steps=4, macro_ms=500),
        "help": diagnose(temp_c=84, stutter=True)}, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
