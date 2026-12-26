# Valhalla OS sobre a LineageOS oficial — Odin 2 Portal

**Estado: nunca foi ligado num aparelho.** As imagens foram conferidas no
computador. É um teste, com risco de o Odin não ligar até ser restaurado.

## Só comece se tiver

- o firmware **stock da AYN para o Odin 2 Portal** (não o do Odin 2 comum) e o
  procedimento de restauração dela;
- cópia dos seus saves e arquivos em outro lugar: **a instalação da LineageOS
  apaga tudo**;
- um computador com `adb` e `fastboot` (Windows, Linux ou macOS).

## Preparar o Windows 11

1. Extraia o pacote inteiro numa pasta (botão direito → Extrair tudo). Não rode
   de dentro do zip.
2. Baixe o **SDK Platform-Tools** em
   https://developer.android.com/tools/releases/platform-tools e extraia: a
   pasta `platform-tools` deve ficar ao lado do `instalar.bat`.
3. No Odin: Configurações → Sobre → toque 7 vezes em "Número da versão". Depois,
   em Opções do desenvolvedor, ligue a **Depuração USB**.

### Driver no Windows

O modo de gravação precisa do **Google USB Driver**:
https://developer.android.com/studio/run/win-usb. Extraia-o. Com o Odin nesse
modo, abra o Gerenciador de Dispositivos, botão direito no item com aviso
amarelo → Atualizar driver → Procurar no computador → Permitir que eu escolha →
Com disco → `android_winusb.inf` → **Android Bootloader Interface**.

Teste antes de gravar qualquer coisa: abra um terminal na pasta `platform-tools`,
rode `.\adb reboot fastboot`, espere e rode `.\fastboot devices`. Tem que aparecer
uma linha. Volte com `.\fastboot reboot`.

## Ordem

1. **LineageOS oficial.** Siga o guia
   https://wiki.lineageos.org/devices/odin2portal/install/ com o arquivo
   `lineage-24.0-20261221-nightly-odin2portal-signed.zip`. Precisa ser essa
   versão. Ele exige o Android 13 original, atualizado, antes de começar.
2. **Use o Odin assim por um tempo.** Ligue, confira controle, som, Wi-Fi e
   ventoinha. Se algo falhar aqui, não é o Valhalla.
3. **Launcher e serviço de energia.** No Windows, clique duas vezes em
   `instalar.bat` e escolha **1**. Se o Windows avisar que não conhece o
   arquivo: Mais informações → Executar assim mesmo. No Linux e macOS:
   ```bash
   export VALHALLA_RESTORE_CONFIRMED=true   # só se for verdade
   ./instalar.sh sistema
   ```
   Depois escolha Valhalla OS em Configurações → Apps → Apps padrão → App de
   tela inicial. Teste Econômico, Balanceado e Performance.
4. **GPU a 719 MHz, por último e só se o resto estiver estável.** No Windows,
   opção **2**. No Linux e macOS:
   ```bash
   ./instalar.sh gpu
   ```
   Antes disso o modo Ultra abre o jogo em Performance e avisa. O seu chip pode
   não aguentar 719 MHz: travamento ou defeito na imagem é sinal de voltar.

## Voltar atrás

- **GPU:** opção **3** no Windows, ou `./instalar.sh gpu-original`. Se o Odin não ligar: desligado, segure
  Volume − e Power, e no computador (no Windows, com `platform-tools\fastboot`):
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
