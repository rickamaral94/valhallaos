#!/usr/bin/env bash
# Liga o Valhalla OS a uma árvore LineageOS que já compila para o odin2portal.
# Só muda arquivos dentro dessa árvore; não fala com o aparelho.
# Pode ser repetido: o que já está aplicado fica como está.
#
#   vendor/valhalla/rom/setup.sh [arvore] [ValhallaLauncher.apk]
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)
top=${1:-$here/../..}
launcher=$here/android/launcher
apk=${2:-$launcher/app/build/outputs/apk/release/app-release-unsigned.apk}

fail() { echo "setup.sh: $*" >&2; exit 1; }

top=$(cd "$top" 2>/dev/null && pwd -P) || fail "árvore não encontrada: $1"
[ -f "$top/build/envsetup.sh" ] || fail "$top não é uma árvore LineageOS"
[ "$(realpath -m "$top/vendor/valhalla")" = "$here" ] ||
    fail "este repositório precisa estar em $top/vendor/valhalla"
[ -f "$apk" ] || fail "falta o APK do launcher. Em android/launcher: gradle :app:assembleRelease"

patches=(
    "device/ayn/odin2portal|$here/rom/patches/device_ayn_odin2portal.patch"
    "kernel/ayn/qcs8550-devicetrees|$here/kernel/for-galaxy/0001-gpu-719mhz-for-galaxy.patch"
)

# Look at everything first, so a refusal leaves the tree untouched.
todo=()
for entry in "${patches[@]}"; do
    dir=$top/${entry%%|*} patch=${entry#*|}
    [ -d "$dir" ] || fail "falta ${entry%%|*} (rode antes: breakfast odin2portal)"
    if git -C "$dir" apply --reverse --check "$patch" 2>/dev/null; then
        echo "já aplicado: ${entry%%|*}"
    elif git -C "$dir" apply --check "$patch"; then
        todo+=("$entry")
    else
        fail "$(basename "$patch") não serve nesta versão de ${entry%%|*}; nada foi mudado"
    fi
done

for entry in ${todo[@]+"${todo[@]}"}; do
    git -C "$top/${entry%%|*}" apply "${entry#*|}"
    echo "aplicado: ${entry%%|*}"
done
mkdir -p "$launcher/prebuilt"
cp "$apk" "$launcher/prebuilt/ValhallaLauncher.apk"
echo "launcher: $(basename "$apk")"
echo "Pronto. Próximo passo em vendor/valhalla/rom/README.md."
