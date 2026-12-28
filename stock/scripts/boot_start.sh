#!/system/bin/sh
# Valhalla: o pservice da AYN roda "sh /data/boot_start.sh &" ao ligar.
# Espera o Android e liga o teto (teto.sh) para os modos do launcher valerem.
# Desligar sem root, pelo PC:  adb shell settings put global valhalla_teto 0
# Tambem liga a curva de volume (volume.sh), se e o equalizador (som.sh), se instalados;
# desligar: valhalla_volume 0 e valhalla_som 0
# Trava: apos 3 partidas seguidas com menos de 3 min no ar, nao liga mais
# (zera sozinho numa partida que passe de 3 min).
umask 077
D=/data/valhalla; L=$D/boot.log; N=$D/partidas
n=$(cat $N 2>/dev/null); n=$((${n:-0}+1)); echo $n > $N
i=0; while [ "$(getprop sys.boot_completed)" != 1 ]; do
  i=$((i+1)); [ $i -gt 90 ] && { echo "Android nao terminou de ligar" > $L; exit; }; sleep 2
done
sleep 5
if [ $n -gt 3 ]; then r="NAO ligou: $n partidas curtas seguidas"
elif [ "$(settings get global valhalla_teto)" = 0 ]; then r="NAO ligou: desligado em settings"
else sh $D/teto.sh liga > $D/saida 2>&1; r=$(cat $D/saida) # com $(...) direto o teto segura o pipe e isto trava
fi
v="sem volume.sh"
if [ -f $D/volume.sh ]; then
  if [ $n -gt 3 ] || [ "$(settings get global valhalla_volume)" = 0 ]; then v="nao ligado"
  else v=$(sh $D/volume.sh liga 2>&1); fi
fi
e="sem som.sh" # depois do volume, que reinicia o servico de som
if [ -f $D/som.sh ]; then
  if [ $n -gt 3 ] || [ "$(settings get global valhalla_som)" = 0 ]; then e="nao ligado"
  else sh $D/som.sh liga > $D/saida 2>&1; e=$(cat $D/saida); fi
fi
echo "$(date '+%d/%m %H:%M:%S') partida $n: $r | volume: $v | equalizador: $e" > $L
sleep 180; echo 0 > $N
