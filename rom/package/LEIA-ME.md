# Valhalla OS sobre a LineageOS oficial — Odin 2 Portal

**Estado: nunca foi ligado num aparelho.** As imagens foram conferidas no
computador. É um teste, com risco de o Odin não ligar até ser restaurado.

## Só comece se tiver

- o firmware **stock da AYN para o Odin 2 Portal** (não o do Odin 2 comum) e o
  procedimento de restauração dela;
- cópia dos seus saves e arquivos em outro lugar: **a instalação da LineageOS
  apaga tudo**;
- um computador com `adb` e `fastboot`. O instalador roda em Linux e macOS.

## Ordem

1. **LineageOS oficial.** Siga o guia
   https://wiki.lineageos.org/devices/odin2portal/install/ com o arquivo
   `lineage-24.0-20261221-nightly-odin2portal-signed.zip`. Precisa ser essa
   versão. Ele exige o Android 13 original, atualizado, antes de começar.
2. **Use o Odin assim por um tempo.** Ligue, confira controle, som, Wi-Fi e
   ventoinha. Se algo falhar aqui, não é o Valhalla.
3. **Launcher e serviço de energia:**
   ```bash
   export VALHALLA_RESTORE_CONFIRMED=true   # só se for verdade
   ./instalar.sh sistema
   ```
   Depois escolha Valhalla OS em Configurações → Apps → Apps padrão → App de
   tela inicial. Teste Econômico, Balanceado e Performance.
4. **GPU a 719 MHz, por último e só se o resto estiver estável:**
   ```bash
   ./instalar.sh gpu
   ```
   Antes disso o modo Ultra abre o jogo em Performance e avisa. O seu chip pode
   não aguentar 719 MHz: travamento ou defeito na imagem é sinal de voltar.

## Voltar atrás

- **GPU:** `./instalar.sh gpu-original`. Se o Odin não ligar: desligado, segure
  Volume − e Power, e no computador:
  ```bash
  fastboot flash vendor_boot vendor_boot-original.img
  fastboot flash dtbo dtbo-original.img
  fastboot reboot
  ```
- **Sistema:** no recovery, reinstale o mesmo zip oficial da LineageOS com
  `adb -d sideload`. Ele troca todas as partições e remove o Valhalla.
- **Tudo:** firmware stock da AYN, pelo procedimento dela.

## Atualizações

Uma atualização oficial da LineageOS remove o Valhalla. É preciso montar um
pacote novo para cada versão (`rom/package/package.py`).
