#!/system/bin/sh
# Deixa fixos a curva de volume e o equalizador (como root). Antes, mandar para /data/local/tmp:
# boot_start.sh e volume.sh, ou boot_start.sh, som.sh, som.dex e som.cfg.
#   sh inst-som.sh volume|equalizador|remove
umask 077; D=/data/valhalla; T=/data/local/tmp; B=/data/boot_start.sh
parte() { # confere tudo antes de mexer; guarda o inicio atual uma vez
  grep -q Valhalla $B 2>/dev/null && [ -f $D/teto.sh ] || { echo "PAROU: o inicio automatico do Valhalla nao esta instalado"; exit 1; }
  for a in boot_start.sh "$@"; do [ -s $T/$a ] || { echo "PAROU: falta $a"; exit 1; }; case $a in *.sh) sh -n $T/$a || { echo "PAROU: $a com erro"; exit 1; };; esac; done
  [ -f $D/boot_start-antes-do-som.sh ] || cp $B $D/boot_start-antes-do-som.sh || exit 1
}
inicio() { cp $T/boot_start.sh $B.novo && chmod 700 $B.novo && mv $B.novo $B && cmp $T/boot_start.sh $B && echo "instalado: liga sozinho a cada partida"; }
case $1 in
  volume)
    parte volume.sh; cp $T/volume.sh $D/volume.sh && chmod 700 $D/volume.sh || exit 1
    r=$(sh $D/volume.sh desliga; sh $D/volume.sh liga); echo "$r"
    case $r in *"ligado e conferido") ;; *) sh $D/volume.sh desliga; rm -f $D/volume.sh; echo "NAO instalado: a curva nao foi confirmada"; exit 1;; esac
    inicio;;
  equalizador)
    parte som.sh som.dex som.cfg; [ -f $D/som.sh ] && sh $D/som.sh desliga >/dev/null
    for a in som.sh som.dex som.cfg; do cp $T/$a $D/$a && chmod 600 $D/$a || exit 1; done
    sh $D/som.sh liga > $D/saida 2>&1; cat $D/saida
    grep -qE "^(ligado|sem ajuste):" $D/saida || { rm -f $D/som.sh $D/som.dex $D/som.cfg; echo "NAO instalado"; exit 1; }
    inicio;;
  remove)
    [ -f $D/som.sh ] && sh $D/som.sh desliga; [ -f $D/volume.sh ] && sh $D/volume.sh desliga
    rm -f $D/volume.sh $D/tabela.xml $D/som.sh $D/som.dex $D/som.cfg $D/som.log $D/som.pid
    [ -f $D/boot_start-antes-do-som.sh ] && cp $D/boot_start-antes-do-som.sh $B && chmod 700 $B; echo removido;;
  *) echo "uso: inst-som.sh volume|equalizador|remove";;
esac
