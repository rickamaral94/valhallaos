#!/system/bin/sh
# Equalizador do Valhalla (android/som). Vale para o som todo do Android; desligar solta o efeito na hora.
#   sh som.sh liga|desliga|estado|atraso      (como root)
# Nao ligar mais ao iniciar, pelo PC:  adb shell settings put global valhalla_som 0
D=/data/valhalla; J=$D/som.dex; C=$D/som.cfg; P=$D/som.pid; L=$D/som.log
diz() { echo "$*"; }
vivo() { p=$(cat $P 2>/dev/null); [ "$p" ] && tr '\0' ' ' < /proc/$p/cmdline 2>/dev/null | grep -q "ValhallaSom roda"; }
para() { vivo || return 0; kill $p; i=0; while vivo; do i=$((i+1)); [ $i -gt 10 ] && kill -9 $p; [ $i -gt 15 ] && return 1; sleep 0.3; done; rm -f $P; }
case $1 in
  liga)
    vivo && { diz "ja esta ligado"; exit 0; }
    [ -s $J ] && [ -s $C ] || { diz "PAROU: falta som.dex ou som.cfg"; exit 1; }
    : > $L; chmod 600 $L
    CLASSPATH=$J app_process / ValhallaSom roda $C >> $L 2>&1 < /dev/null &
    echo $! > $P; i=0
    while [ $i -lt 24 ]; do i=$((i+1)); sleep 0.5
      grep -qE "ligado:|sem ajuste:" $L && { diz "$(tail -1 $L | cut -d' ' -f3-)"; exit 0; }
      vivo || break; done
    para; diz "FALHOU, som original mantido: $(tail -1 $L)"; exit 1;;
  desliga) para && diz desligado || { diz "FALHOU: nao parou"; exit 1; };;
  estado) vivo && diz "ligado" || diz desligado; tail -3 $L 2>/dev/null;;
  atraso) CLASSPATH=$J app_process / ValhallaSom atraso 2>&1 | tail -1;;
  *) diz "uso: som.sh liga|desliga|estado|atraso";;
esac
