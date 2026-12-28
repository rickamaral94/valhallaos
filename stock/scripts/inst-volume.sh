#!/system/bin/sh
# Deixa a curva de volume fixa (como root). Antes, mandar volume.sh e boot_start.sh
# para /data/local/tmp. Guarda o boot_start.sh atual e o repoe se algo falhar.
#   sh inst-volume.sh instala|remove
umask 077; D=/data/valhalla; T=/data/local/tmp; B=/data/boot_start.sh
case $1 in
  instala)
    grep -q Valhalla $B 2>/dev/null && [ -f $D/teto.sh ] || { echo "PAROU: o inicio automatico do Valhalla nao esta instalado"; exit 1; }
    sh -n $T/volume.sh && sh -n $T/boot_start.sh && grep -q volume.sh $T/boot_start.sh || { echo "PAROU: arquivo com erro"; exit 1; }
    [ -f $D/boot_start-antes-do-volume.sh ] || cp $B $D/boot_start-antes-do-volume.sh || exit 1
    cp $T/volume.sh $D/volume.sh && chmod 700 $D/volume.sh || exit 1
    r=$(sh $D/volume.sh desliga; sh $D/volume.sh liga); echo "$r"
    case $r in *"ligado e conferido") ;; *) sh $D/volume.sh desliga; rm -f $D/volume.sh; echo "NAO instalado: a curva nao foi confirmada"; exit 1;; esac
    cp $T/boot_start.sh $B.novo && chmod 700 $B.novo && mv $B.novo $B && cmp $T/boot_start.sh $B && echo "instalado: liga sozinho a cada partida";;
  remove)
    [ -f $D/volume.sh ] && sh $D/volume.sh desliga; rm -f $D/volume.sh $D/tabela.xml
    [ -f $D/boot_start-antes-do-volume.sh ] && cp $D/boot_start-antes-do-volume.sh $B && chmod 700 $B; echo removido;;
  *) echo "uso: inst-volume.sh instala|remove";;
esac
