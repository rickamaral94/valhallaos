#!/system/bin/sh
# Duas perguntas, sem gravar nada no cartao nem nos jogos:
# 1) quantos blocos de memoria o jogo aberto usa, contra o limite do sistema;
# 2) se outra leitura antecipada ou outro escalonador le mais rapido.
#   testa-leitura.sh blocos pacote
#   testa-leitura.sh disco "/caminho/arquivo grande" sda|mmcblk1
Z=${RAIZ:-}; O=$Z/data/local/tmp/leitura.txt; : > $O; chmod 666 $O; diz() { echo "$*" >> $O; }
case $1 in
  blocos)
    lim=$(cat $Z/proc/sys/vm/max_map_count)
    for p in $(pidof "$2"); do u=$(wc -l < $Z/proc/$p/maps); diz "$2 pid=$p blocos=$u limite=$lim uso=$((u*100/lim))%"; done
    [ -s $O ] || diz "$2 nao esta aberto";;
  disco)
    a=$2; q=$Z/sys/block/$3/queue; [ -r "$a" ] && [ -e $q/read_ahead_kb ] || { diz "PAROU: arquivo ou disco nao existe"; exit 1; }
    ra=$(cat $q/read_ahead_kb); es=$(sed 's/.*\[\(.*\)\].*/\1/' $q/scheduler); mb=$(($(stat -c %s "$a")/1048576))
    [ $mb -ge 1024 ] || { diz "PAROU: preciso de um arquivo de 1 GB ou mais"; exit 1; }
    fim() { trap - EXIT HUP INT TERM; echo $ra > $q/read_ahead_kb; echo $es > $q/scheduler; diz "fim leitura_antecipada=$(cat $q/read_ahead_kb) escalonador=$(cat $q/scheduler)"; exit; }
    trap fim EXIT HUP INT TERM
    ms() { awk '{printf "%d",$1*1000}' $Z/proc/uptime; }
    for v in "$ra $es" "128 $es" "2048 $es" "$ra mq-deadline" "$ra kyber" "$ra $es"; do
      set -- $v; echo $1 > $q/read_ahead_kb; echo $2 > $q/scheduler
      sync; echo 1 > $Z/proc/sys/vm/drop_caches; t=$(ms); dd if="$a" of=/dev/null bs=1M count=256 2>/dev/null; s=$(($(ms)-t))
      # 120 pedacos de 64 KB espalhados: mais parecido com um jogo carregando
      echo 1 > $Z/proc/sys/vm/drop_caches; i=0; t=$(ms)
      while [ $i -lt 120 ]; do dd if="$a" of=/dev/null bs=64k count=1 skip=$(((i*7919)%(mb*16-1))) 2>/dev/null; i=$((i+1)); done; r=$(($(ms)-t))
      diz "antecipada=$1 escalonador=$2 seguida=$((s>0?256000/s:0))MB/s espalhada=${r}ms"
    done;;
  *) echo "uso: testa-leitura.sh blocos pacote | disco arquivo sda|mmcblk1";;
esac
