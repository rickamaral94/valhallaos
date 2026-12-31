#!/usr/bin/env bash
# Instala o Valhalla OS num Odin 2 Portal que já está rodando a LineageOS
# oficial da versão indicada em build.txt. Leia LEIA-ME.md antes.
#
#   ./instalar.sh sistema     launcher e serviço de energia
#   ./instalar.sh gpu         GPU a 692 MHz, só no Ultra (depois do sistema)
#   ./instalar.sh gpu-volta   tabela original da GPU
#   ./instalar.sh controle    controle embutido com metade da espera
#   ./instalar.sh controle-volta   driver original do controle
set -euo pipefail
cd "$(dirname "$0")"

fail() { echo "PAROU: $*" >&2; exit 1; }

case ${1:-} in
    sistema) images=(system_ext:system_ext.img) ;;
    gpu) images=(vendor_boot:vendor_boot-692.img) ;;
    gpu-volta) images=(vendor_boot:vendor_boot-original.img) ;;
    controle) images=(vendor_dlkm:vendor_dlkm-controle.img) ;;
    controle-volta) images=(vendor_dlkm:vendor_dlkm-original.img) ;;
    *) sed -n '2,9p' "$0"; exit 1 ;;
esac

[ "${VALHALLA_RESTORE_CONFIRMED:-}" = true ] ||
    fail "só com backup verificado e o firmware stock da AYN para o Portal em mãos. Veja LEIA-ME.md."
if command -v sha256sum >/dev/null; then sha256sum --quiet -c SHA256SUMS; else shasum -a 256 -c SHA256SUMS >/dev/null; fi ||
    fail "arquivo corrompido; baixe o pacote de novo"

prop() { adb shell getprop "$1" | tr -d '\r'; }
[ "$(adb get-state 2>/dev/null)" = device ] || fail "ligue o Odin na LineageOS, com a depuração USB autorizada"
[ "$(prop ro.product.device)" = odin2portal ] || fail "este aparelho não é um Odin 2 Portal com LineageOS"
[ "$(prop ro.system_ext.build.version.incremental)" = "$(cat build.txt)" ] ||
    fail "a LineageOS instalada não é a versão $(cat build.txt), para a qual este pacote foi feito"
google=nao
[ -z "$(adb shell pm path com.google.android.gsf 2>/dev/null | tr -d '\r')" ] || google=sim
[ "$google" = "$(cat google.txt)" ] ||
    fail "Play Store no aparelho: $google; no pacote: $(cat google.txt). Precisam ser iguais, senão a Play Store para de funcionar"
if [ "$1" = gpu ]; then # sem o serviço, nada segura os 692 MHz fora do Ultra
    [ -n "$(adb shell pm list features 2>/dev/null | tr -d '\r' | grep -x feature:org.valhallaos.supervisor)" ] ||
        fail "instale primeiro o sistema e confira que ele liga"
fi
battery=$(adb shell cat /sys/class/power_supply/battery/capacity 2>/dev/null | tr -d '\r' || true)
[[ $battery =~ ^[0-9]+$ ]] || battery=$(adb shell dumpsys battery | tr -d '\r' | sed -n 's/^ *level: //p')
[ "${battery:-0}" -ge 50 ] || fail "carregue a bateria até 50%"

adb reboot fastboot
var() { fastboot getvar "$1" 2>&1 | sed -n "s/^$1: *//p" | tr -d '\r'; }
[ "$(var is-userspace)" = yes ] || fail "o Odin não entrou no fastbootd; nada foi gravado"
[ "$(var product)" = odin2portal ] || fail "aparelho inesperado; nada foi gravado"
[ "$(var snapshot-update-status)" = none ] || fail "há uma atualização pendente. Ligue o Odin, espere alguns minutos e tente de novo"

for image in "${images[@]}"; do fastboot flash "${image%%:*}" "${image#*:}"; done
fastboot reboot
echo "Gravado. A primeira inicialização pode demorar alguns minutos."
