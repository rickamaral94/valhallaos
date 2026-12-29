#!/usr/bin/env python3
"""Tira do MindTheGapps o que um console não usa e deixa a Play Store.

  google_leve.py MindTheGapps-....zip saida.zip

Só copia: nenhum arquivo que fica é alterado. O instalador do próprio pacote já
prevê a falta dos maiores (remove_big_optional_apps). Use o mesmo arquivo de
saída no recovery e no package.py.
"""
import sys
import zipfile
from pathlib import Path

OUT = tuple(f"system/{p}" for p in (
    "product/priv-app/Velvet/", "product/priv-app/VelvetTitan/",  # busca e assistente
    "product/priv-app/AndroidAutoStub/", "product/priv-app/FamilyLinkParentalControls/", "product/priv-app/Wellbeing/",
    "product/priv-app/GoogleRestore/", "system_ext/priv-app/SetupWizard/",  # trazer de um celular antigo
    "product/app/GoogleCalendarSyncAdapter/", "product/app/GoogleContactsSyncAdapter/", "product/app/PrebuiltExchange3Google/",
))
STAYS = ("GoogleServicesFramework.apk", "Phonesky.apk", "gmssystem", "update-binary", "/toybox", "build.prop")


def trim(source: Path, target: Path) -> tuple[int, int]:
    with zipfile.ZipFile(source) as z, zipfile.ZipFile(target, "w") as new:
        if z.testzip() is not None:
            raise SystemExit("pacote do Google corrompido")
        before = after = 0
        for info in z.infolist():
            before += info.file_size
            if info.filename.startswith(OUT):
                continue
            after += info.file_size
            new.writestr(info, z.read(info), compress_type=info.compress_type)
        names = [f"/{n}" for n in new.namelist()]
        missing = [s for s in STAYS if not any(s in n for n in names)]
        if missing:
            raise SystemExit(f"pacote do Google inesperado: falta {missing}")
    return before, after


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    before, after = trim(Path(sys.argv[1]), Path(sys.argv[2]))
    print(f"{before / 1e6:.0f} MB -> {after / 1e6:.0f} MB")
