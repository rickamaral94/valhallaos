#!/usr/bin/env python3
"""Valida catálogo de aplicativos e recomenda edição Google (dry-run)."""
import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
REQUIRED_CATEGORIES = {"internet", "arquivos", "lojas", "midia", "ferramentas", "sistema"}
REQUIRED_APPS = {"browser", "files", "play_store", "android_settings", "all_apps"}


def load_json(name):
    return json.loads((ROOT / "config" / name).read_text(encoding="utf-8"))


def validate():
    apps = load_json("apps.json")
    google = load_json("google-services.json")
    errors = []
    categories = {c["id"]: c for c in apps.get("categories", [])}
    missing = REQUIRED_CATEGORIES - categories.keys()
    if missing:
        errors.append(f"categorias ausentes: {sorted(missing)}")
    seen = set()
    for category in apps.get("categories", []):
        if not category.get("apps"):
            errors.append(f"categoria vazia: {category.get('id')}")
        for app in category.get("apps", []):
            if app["id"] in seen:
                errors.append(f"app duplicado: {app['id']}")
            seen.add(app["id"])
            if app.get("refresh_hz") not in (60, 90, 120, 144, 165):
                errors.append(f"refresh inválido: {app['id']}")
            if app.get("profile") not in ("eco", "balanced", "performance", "ultra"):
                errors.append(f"perfil inválido: {app['id']}")
    missing_apps = REQUIRED_APPS - seen
    if missing_apps:
        errors.append(f"apps obrigatórios ausentes: {sorted(missing_apps)}")
    editions = google.get("editions", {})
    for edition in ("full", "lite", "microg_experimental"):
        if edition not in editions:
            errors.append(f"edição Google ausente: {edition}")
            continue
        integrity = editions[edition].get("play_integrity", {})
        if integrity.get("device_or_strong_guaranteed") is not False:
            errors.append(f"{edition} não pode garantir Device/Strong Integrity")
    if editions.get("full", {}).get("play_store") is not True:
        errors.append("Full precisa declarar Play Store")
    if editions.get("lite", {}).get("play_store") is not False:
        errors.append("Lite precisa declarar ausência de Play Store")
    if google.get("recommended_default") != "lite":
        errors.append("padrão do projeto deve ser Lite")
    return errors


def recommend(needs_play_store=False, needs_google_login=False, wants_degoogle=False,
              accepts_experimental=False):
    """Retorna edição e motivo; nunca promete Play Integrity Device/Strong."""
    if needs_play_store or needs_google_login:
        return {
            "edition": "full",
            "reason": "Play Store/login Google exigem serviços Google reais; Integrity Device/Strong continua sem garantia em ROM custom.",
        }
    if wants_degoogle and accepts_experimental:
        return {
            "edition": "microg_experimental",
            "reason": "Compatibilidade parcial com APIs Google, assumindo signature spoofing restrito e fragilidade.",
        }
    return {
        "edition": "lite",
        "reason": "Padrão leve para jogos, com F-Droid/Obtainium/APKs verificados e navegador aberto.",
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("validate", "recommend"))
    parser.add_argument("--needs-play-store", action="store_true")
    parser.add_argument("--needs-google-login", action="store_true")
    parser.add_argument("--wants-degoogle", action="store_true")
    parser.add_argument("--accepts-experimental", action="store_true")
    args = parser.parse_args()
    if args.command == "validate":
        errors = validate()
        if errors:
            print("INVÁLIDO")
            for error in errors:
                print("-", error)
            raise SystemExit(1)
        print("OK: catálogo de aplicativos e edições Google válidos")
        return
    print(json.dumps(recommend(args.needs_play_store, args.needs_google_login,
                               args.wants_degoogle, args.accepts_experimental),
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
