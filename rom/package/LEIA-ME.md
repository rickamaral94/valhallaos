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
   `lineage-24.0-20261228-nightly-odin2portal-signed.zip`. Precisa ser essa
   versão. Ele exige o Android 13 original, atualizado, antes de começar.
   **Play Store (opcional):** no recovery, logo depois da LineageOS e antes de
   ligar pela primeira vez. O pacote Valhalla precisa ter sido montado com o
   mesmo arquivo do Google (`google.txt` diz `sim`); o instalador confere.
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
A GPU fica no clock de fábrica (680 MHz). O 719 foi testado neste aparelho em
26 e 27/12/2026 e não funciona: o jogo cai para cerca de 1 FPS. No Ultra, o jogo
abre em Performance.

## Voltar atrás

- **Sistema:** no recovery, reinstale o mesmo zip oficial da LineageOS com
  `adb -d sideload`. Ele troca todas as partições e remove o Valhalla.
- **Tudo:** firmware stock da AYN, pelo procedimento dela.

## Atualizações

Uma atualização oficial da LineageOS remove o Valhalla. É preciso montar um
pacote novo para cada versão (`rom/package/package.py`).
