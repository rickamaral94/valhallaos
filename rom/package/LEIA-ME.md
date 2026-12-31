# Valhalla OS sobre a LineageOS oficial — Odin 2 Portal

**Estado: a 0.40.0 roda num Odin 2 Portal desde 29/12/2026**, com a GPU a 692 MHz.
Cada versão nova é conferida só no computador e num Android simulado antes de ir
para o aparelho. Há risco de o Odin não ligar até ser restaurado.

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
4. **GPU a 692 MHz (opcional).** Só depois de o passo 3 ligar e funcionar: rode o
   instalador e escolha **2**. Grava a `vendor_boot`, que participa da partida. O
   692 vale só no Ultra, escolhido por jogo; os outros modos param em 680. Sem este
   passo, um jogo em Ultra abre em Performance. Medido na AYN: +1,76% em conta pura.
   Ligado na LineageOS em 29/12/2026. Para voltar, opção **3**.
5. **Controle embutido mais rápido (opcional).** `./instalar.sh controle` (ou opção 4
   no Windows): o controle manda dados a cada 6 ms em vez de 12, medido girando os
   analógicos. Para voltar: `./instalar.sh controle-volta` (opção 5).

700 MHz ou mais não funciona neste aparelho: a GPU cai para 19,2 MHz.

## Voltar atrás

- **Sistema:** no recovery, reinstale o mesmo zip oficial da LineageOS com
  `adb -d sideload`. Ele troca todas as partições e remove o Valhalla.
- **Tudo:** firmware stock da AYN, pelo procedimento dela.

## Atualizações

Uma atualização oficial da LineageOS troca esta partição e remove o Valhalla. Por
isso o atualizador dela não vem no pacote. Nada aqui apaga jogos ou saves:

- **Só o Valhalla mudou:** rode o instalador do pacote novo, com o Odin ligado.
- **A LineageOS mudou:** monte um pacote para a versão nova
  (`rom/package/package.py`). Depois, no recovery e sem formatar: `adb -d sideload`
  da LineageOS nova, `adb -d sideload` do mesmo arquivo do Google usado no
  pacote, ligar uma vez e rodar o instalador. A cada passo, um sim de quem usa.

## Se o Valhalla não abrir

Depois de três quedas seguidas aparece uma tela simples, com três botões: tentar de
novo, usar a tela inicial da LineageOS ou abrir os ajustes do Android. Na tela da
LineageOS, o ícone "Valhalla OS" traz de volta.
