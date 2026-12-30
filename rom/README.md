# Valhalla OS sobre o LineageOS do Odin 2 Portal

O que esta pasta acrescenta à ROM `lineage_odin2portal`:

| Peça | Papel |
|---|---|
| `valhallad` (`../supervisor`) | serviço do sistema que aplica os modos de energia |
| `valhalla-input` (`../supervisor`) | turbo e toque mapeado |
| `ValhallaLauncher` (`../android/launcher`) | tela inicial; pede os modos ao serviço |
| `org.valhallaos.supervisor.xml` | avisa o launcher de que os modos são reais |
| `sepolicy/` | só o launcher fala com o serviço; o serviço só alcança CPU, GPU, ventoinha e sensores |

O Launcher3 continua instalado: é ele que desenha os aplicativos recentes.

**Estado:** o serviço compila para arm64 e a política SELinux completa compila,
em `user` e `userdebug`, com as fontes de `lineage-24.0`. O pacote sobre a LineageOS
oficial roda num Odin 2 Portal desde 29/12/2026 (0.41.0 desde 30/12). **A ROM inteira
ainda não foi compilada.**

## Antes de tudo

Sem pacote stock oficial da AYN + procedimento de restauração confirmado +
backup verificado, **não há flash**. Por isso a árvore se recusa a compilar com
o Valhalla enquanto quem compila não declarar
`VALHALLA_RESTORE_CONFIRMED=true`.

## Dois caminhos

- **Sem compilar o Android:** `package/package.py` acrescenta o Valhalla à
  imagem oficial da LineageOS, em segundos e num PC comum. Seção seguinte.
- **ROM completa:** compilar tudo, num PC grande. Seção "Compilar".

## Pacote sobre a LineageOS oficial

```bash
rom/package/package.py lineage-24.0-20261228-nightly-odin2portal-signed.zip \
  valhallad valhalla-input launcher-assinado.apk saida/
```

- O zip vem de https://download.lineageos.org/devices/odin2portal/builds.
- `valhallad`: compilado com o NDK para arm64, com `-DVALHALLA_ALLOW_SYSFS_WRITE`
  e `-static-libstdc++ -llog`.
- `valhalla-input`: `input_map.cpp` e `valhalla_input.cpp`, com `-static-libstdc++ -llog`.
- O launcher é assinado com uma chave própria. **Guarde a chave**: sem ela não
  dá para atualizar o launcher. Ela nunca entra neste repositório.
- O script recusa a imagem se algo nela for diferente do que foi conferido.

Diferenças para a ROM compilada: o launcher roda como app privilegiado, não com
a assinatura da plataforma, e o Odin compila a política SELinux ao ligar.
Instalação e volta: `package/LEIA-ME.md`.

Conferido em 29/12/2026 com a imagem de 28/12: as regras de `valhalla.cil`, com as
da 0.8.0, são aceitas pelo `secilc` da própria imagem; a política dela e a
pré-compilada têm a soma que `package.py` exige; `setup.sh` aplica no código
atual do aparelho. O pacote dessa versão foi montado no Windows, com o debugfs do
Cygwin: 7 arquivos novos, 3 de SELinux alterados e os demais idênticos aos
oficiais. A permissão `DUMP` do launcher está declarada em
`org.valhallaos.supervisor.xml`; sem isso o aparelho não terminaria de ligar.
Ligou no Odin em 29/12/2026. O patch de GPU a 719 MHz (`../kernel/for-galaxy`) saiu do
pacote e da ROM: neste aparelho ele derruba os jogos para cerca de 1 FPS.

### O que esconde o Android

| O que aparecia | Agora |
|---|---|
| Animação de ligar | `bootanimation.zip`, desenhada por `bootanimation/BootAnimation.java` e posta por `valhalla.rc` |
| "O telefone está iniciando" | `lock/BootScreen.kt` |
| Barras, painel de cima e recentes | desligados por `console/AndroidBars.kt`, também dentro dos jogos |
| Painel de volume | `console/VolumeOverlay.kt` assume as teclas, também nos jogos; `overlay/framework` faz o Android entregá-las |
| Tela branca antes do launcher | `lock/BootScreen.kt` fica até ele aparecer; `values-v31/themes.xml` |
| Faíscas ao ligar na tomada | `overlay/systemui` joga o efeito para fora da tela |
| Tema claro | escuro a cada partida, por `valhalla.rc` |
| Menu do botão de ligar | `console/PowerMenu.kt`, também sobre os jogos |
| Assistentes da LineageOS e do Google | fora do pacote; `ui/WelcomeScreen.kt` recebe a pessoa e `console/FirstRun.kt` avisa o Android que a configuração acabou |
| Atualizador, cartão de emergência, carteira, papéis de parede e backup de celular | fora do pacote (`NOT_HERE` em `package.py`) |
| SMS, impressão, agenda, gravador e efeitos de som da LineageOS | desligados uma vez, na primeira partida, por `enxuto.sh` |
| Launcher que não abre | `lock/SafeStart.kt`: depois de três quedas, uma tela simples para tentar de novo ou usar a da LineageOS |
| Cores do Android em pedidos, avisos e ajustes | a paleta inteira sai da nossa cor (`console/FirstRun.kt`); `overlay/permission` cobre o fundo do pedido de permissão |
| Faixa cinza entre duas telas | `overlay/framework`, `overview_background` |
| Inglês e hora de Londres na primeira partida | português e Brasília até a pessoa escolher, por `valhalla.rc` |
| Ajustes de Wi-Fi, Bluetooth, som e tela | páginas do launcher, com teclado para o controle |

Conferido em 29/12/2026 num Android 17 simulado (imagem x86_64 do Google, não a
LineageOS): liga direto no launcher, com as permissões já dadas; Wi-Fi liga,
desliga, entra numa rede sem senha e a esquece; segurar o botão de ligar abre o
nosso menu, que reinicia e desliga; as teclas de volume mostram a nossa barra sobre
outro aplicativo e, sem o launcher, a do Android volta. Não esconda o painel do
Android (`enable_volume_ui`): sem ele as teclas deixam de mudar o volume. A regra nova de SELinux foi aceita
pelo `secilc` com a política completa da LineageOS de 28/12.

Os ajustes avançados e os pedidos de permissão continuam sendo os do Android, nas nossas
cores. O login do Google é do Google. **Falta testar:** rede com senha, parear um controle e tudo no Odin.

## Compilar

Num PC Linux que já compile o LineageOS (cerca de 300 GB livres), seguindo o
guia oficial da LineageOS para `odin2portal` até o `breakfast` funcionar:

```bash
# 1. trazer este repositório para vendor/valhalla
mkdir -p .repo/local_manifests
curl -Lo .repo/local_manifests/valhalla.xml \
  https://raw.githubusercontent.com/rickamaral94/valhallaos/main/rom/local_manifests/valhalla.xml
repo sync vendor/valhalla

# 2. gerar o launcher (JDK 17 + Android SDK 35)
(cd vendor/valhalla/android/launcher && gradle :app:assembleRelease)

# 3. ligar tudo; pode repetir depois de um repo sync
vendor/valhalla/rom/setup.sh

# 4. só com backup e stock da AYN confirmados
export VALHALLA_RESTORE_CONFIRMED=true
source build/envsetup.sh
breakfast odin2portal
mka bacon
```

`setup.sh` só mexe na árvore. Se um patch não servir na versão baixada, ele
recusa antes de mudar qualquer arquivo.

## Conferir a política SELinux sem compilar a ROM

```bash
python3 rom/check_sepolicy.py <pasta com os repositórios LineageOS>
```

Precisa de `m4` e `checkpolicy` 3.8 ou mais novo. Os repositórios estão
listados no próprio script.
