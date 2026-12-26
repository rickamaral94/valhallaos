#!/usr/bin/env python3
"""Dry-run da política de root controlado Valhalla OS. Não executa root.

Valida config/root.json e simula decisões de concessão: gate de backup/
stock, allowlist default-deny, escopo por jogo sem su direto e auditoria.
"""
import argparse, json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GAME_SCOPES = {"none", "profile_only", "turnip_only", "profile_and_turnip"}


def load_policy(path=ROOT / "config" / "root.json"):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def validate(policy):
    errors = []
    if policy.get("enabled_by_default"):
        errors.append("root não pode nascer ligado")
    gate = policy.get("gate", {})
    if not gate.get("requires_backup_verified") or not gate.get("requires_stock_ayn_restore_confirmed"):
        errors.append("gate backup+stock AYN obrigatório")
    if gate.get("execute_before_gate"):
        errors.append("execução antes do gate proibida")
    sup = policy.get("supervisor", {})
    if sup.get("shell_access") or not sup.get("selinux_enforcing"):
        errors.append("supervisor sem shell e com SELinux enforcing")
    if "voltage_write_v1" not in sup.get("denylist_operations", []):
        errors.append("voltagem fora da v1")
    allow = policy.get("allowlist", {})
    if not allow.get("default_deny"):
        errors.append("allowlist precisa ser default deny")
    if allow.get("per_game_grants", {}).get("direct_su_for_games"):
        errors.append("jogo nunca recebe su direto")
    if not policy.get("audit", {}).get("log_every_grant_and_operation"):
        errors.append("auditoria obrigatória")
    if policy.get("integrity", {}).get("keybox_spoofing"):
        errors.append("sem keybox spoofing")
    return errors


def grant_decision(policy, package, operation, backup_verified, stock_confirmed,
                   game_scope="none", user_confirmed=False):
    """Retorna allow/deny com motivos; toda decisão deve ser auditada."""
    audit = {"package": package, "operation": operation, "game_scope": game_scope}
    if not (backup_verified and stock_confirmed):
        return {"decision": "deny", "reasons": ["gate: backup verificado + stock AYN confirmado"], "audit": audit}
    if operation in policy["supervisor"]["denylist_operations"]:
        return {"decision": "deny", "reasons": ["operação na denylist"], "audit": audit}
    if operation not in policy["supervisor"]["allowlist_operations"]:
        return {"decision": "deny", "reasons": ["operação fora da allowlist"], "audit": audit}
    listed = {a["package"] for a in policy["allowlist"]["apps"]}
    if package in listed:
        return {"decision": "allow", "reasons": ["componente Valhalla OS na allowlist"], "audit": audit}
    if game_scope not in GAME_SCOPES or game_scope == "none":
        return {"decision": "deny", "reasons": ["sem concessão por jogo"], "audit": audit}
    if not user_confirmed:
        return {"decision": "deny", "reasons": ["concessão por jogo exige confirmação do usuário"], "audit": audit}
    scope_ops = {
        "profile_only": {"cpu_ceiling_set", "gpu_ceiling_set", "fan_curve_set", "refresh_rate_set"},
        "turnip_only": {"turnip_bind_mount_per_app"},
        "profile_and_turnip": {"cpu_ceiling_set", "gpu_ceiling_set", "fan_curve_set",
                                "refresh_rate_set", "turnip_bind_mount_per_app"},
    }
    if operation not in scope_ops[game_scope]:
        return {"decision": "deny", "reasons": ["operação fora do escopo concedido ao jogo"], "audit": audit}
    return {"decision": "allow_via_supervisor",
            "reasons": ["supervisor executa; jogo não recebe su"], "audit": audit}


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("cmd", choices=["validate", "demo"])
    a = ap.parse_args()
    policy = load_policy()
    if a.cmd == "validate":
        errors = validate(policy)
        print(json.dumps({"ok": not errors, "errors": errors}, ensure_ascii=False, indent=2))
        raise SystemExit(1 if errors else 0)
    print(json.dumps({
        "antes_do_gate": grant_decision(policy, "org.valhallaos.supervisor", "gpu_ceiling_set", False, False),
        "supervisor_ok": grant_decision(policy, "org.valhallaos.supervisor", "gpu_ceiling_set", True, True),
        "jogo_sem_concessao": grant_decision(policy, "com.exemplo.jogo", "gpu_ceiling_set", True, True),
        "jogo_profile": grant_decision(policy, "com.exemplo.jogo", "gpu_ceiling_set", True, True,
                                       game_scope="profile_only", user_confirmed=True),
        "jogo_shell": grant_decision(policy, "com.exemplo.jogo", "arbitrary_shell", True, True,
                                     game_scope="profile_and_turnip", user_confirmed=True),
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
