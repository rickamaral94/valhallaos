#!/system/bin/sh
# Curva de volume regular: cada toque muda o som na mesma medida.
# Nada do firmware e gravado: a tabela nova so cobre a da AYN enquanto o Odin esta ligado.
# Fixo: inst-som.sh volume faz o boot_start.sh ligar isto a cada partida. O volume maximo nao muda.
# Nao ligar mais, pelo PC:  adb shell settings put global valhalla_volume 0
#   sh volume.sh liga|desliga|estado      (como root, com jogos e videos fechados)
AF=-3600   # alto-falante: ponto mais baixo, em centesimos de dB (AYN: -5800)
FO=-4200   # fone, TV e bluetooth comum: ponto mais baixo (AYN: -5800)
A=/vendor/etc/default_volume_tables.xml; D=/data/valhalla; N=$D/tabela.xml
diz() { echo "$*"; }
ligado() { grep -q " $A " /proc/mounts; }
# o servico de som esta mesmo usando a curva nova? (nenhuma curva da AYN tem estes valores)
pegou() { d=$(dumpsys media.audio_policy 2>/dev/null); case $d in *"$AF"*) case $d in *"$FO"*) return 0;; esac;; esac; return 1; }
som() { # reinicia so o servico de som e espera ele voltar
  p=$(pidof audioserver); setprop ctl.restart audioserver; i=0
  while [ $i -lt 20 ]; do sleep 0.5; i=$((i+1)); q=$(pidof audioserver)
    [ "$q" ] && [ "$q" != "$p" ] && sleep 1 && [ "$(pidof audioserver)" = "$q" ] && dumpsys media.audio_policy 2>/dev/null | grep -q . && return 0; done
  return 1
}
tira() { while ligado; do umount $A || return 1; done; }
case $1 in
  liga)
    ligado && { diz "ja esta ligado"; exit 0; }
    mkdir -p $D; chmod 700 $D
    awk -v af=$AF -v fo=$FO '
      /<reference name=/ { c=""; if(/"DEFAULT_DEVICE_CATEGORY_SPEAKER_VOLUME_CURVE"/) c=af; if(/"DEFAULT_MEDIA_VOLUME_CURVE"/) c=fo
        print; if(c!=""){ print "        <point>1," c "</point>"; print "        <point>100,0</point>"; n++ } next }
      /<\/reference>/ { c="" }
      c!="" && /<point>/ { next }
      { print }
      END { exit n!=2 }' $A > $N || { diz "PAROU: a tabela da AYN nao tem o formato esperado"; exit 1; }
    grep -q '</volumes>' $N || { diz "PAROU: tabela nova incompleta"; exit 1; }
    chown root:root $N; chmod 644 $N; chcon u:object_r:vendor_configs_file:s0 $N || { diz "PAROU: o sistema recusou a etiqueta do arquivo"; exit 1; }
    mount -o bind $N $A || { diz "PAROU: o sistema recusou a troca"; exit 1; }
    som || { diz "o som nao voltou: desfazendo"; tira; som; exit 1; }
    pegou && diz "ligado e conferido" || diz "ligado, mas sem confirmar a curva no servico de som";;
  desliga) ligado || { diz "ja esta desligado"; exit 0; }; tira && som && diz desligado || { diz "FALHOU: reinicie o Odin para voltar ao original"; exit 1; };;
  estado) if ligado; then pegou && diz "ligado e conferido" || diz "ligado, sem confirmar"; else diz desligado; fi
    awk '/<reference name=/{c=/"DEFAULT_DEVICE_CATEGORY_SPEAKER_VOLUME_CURVE"|"DEFAULT_MEDIA_VOLUME_CURVE"/; if(c) print $2} c && /<point>/{gsub(/ |<\/?point>/,""); print "  " $0}' $A | head -40;;
  *) diz "uso: volume.sh liga|desliga|estado";;
esac
