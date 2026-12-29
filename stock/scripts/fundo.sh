#!/system/bin/sh
# Deixa ver o papel de parede atras dos aplicativos abertos: o Android pintava uma cor lisa por cima.
# O papel do Valhalla liga no launcher, em Configuracoes > Sistema.
#   sh fundo.sh liga|desliga      (como root)
P=com.android.launcher3; N=com.android.shell:valhalla
for c in overview_scrim overview_scrim_dark; do
  case $1 in
    liga) cmd overlay fabricate --target $P --name valhalla_$c $P:color/$c 0x1c 0x00000000 && cmd overlay enable --user 0 ${N}_$c;;
    desliga) cmd overlay disable --user 0 ${N}_$c;;
    *) echo "uso: fundo.sh liga|desliga"; exit 1;;
  esac || { echo "FALHOU: $c"; exit 1; }
done
cmd overlay list $P
