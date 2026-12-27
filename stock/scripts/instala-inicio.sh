# Instala o inicio automatico do teto (como root). Copia o que o adb mandou para
# uma pasta que so o root escreve; /data/local/tmp nao serve, outros apps alcancam.
umask 077; D=/data/valhalla; T=/data/local/tmp
[ -e /data/boot_start.sh ] && ! grep -q Valhalla /data/boot_start.sh && { echo "ja existe outro boot_start.sh: parei"; exit 1; }
mkdir -p $D && chown root:root $D && chmod 700 $D
cp $T/teto.sh $D/teto.sh && cp $T/boot_start.sh /data/boot_start.sh || exit 1
chown root:root $D/teto.sh /data/boot_start.sh; chmod 700 $D/teto.sh /data/boot_start.sh
sh -n $D/teto.sh && sh -n /data/boot_start.sh && ls -lZ $D /data/boot_start.sh && md5sum $D/teto.sh /data/boot_start.sh
