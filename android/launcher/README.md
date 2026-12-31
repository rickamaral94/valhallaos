# Valhalla Launcher — Android (Kotlin/Compose)

Launcher real (não mock HTML) do Valhalla OS para o Odin 2 Portal: tela inicial
estilo SteamOS, controlada por gamepad, com biblioteca de jogos, seção
Aplicativos e detalhe por jogo/app com modo de energia pedido ao
supervisor.

**Estado:** a 0.41.0 roda no Odin 2 Portal com Android 17 desde 30/12/2026. 0.42.0 (animação de partida nova) pronta: 163 testes, nenhuma falha, 6 pulados. No Windows, 2 testes de `LibraryTest` falham
porque lá `renameTo` não substitui um arquivo existente; no Android substitui.
`ValhallaOsTest` é pulado sem o binário do `valhallad`.

## O que tem

- `settings.gradle.kts` / `build.gradle.kts` / `app/build.gradle.kts` —
  Gradle Kotlin DSL, versões pinadas em `gradle/libs.versions.toml`
  (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01), compile/target SDK 35,
  minSdk 29, Java 17.
- `app/src/main/AndroidManifest.xml` — `MainActivity` como HOME/DEFAULT e
  também LAUNCHER (testável como app comum na stock). Permissões:
  `WRITE_SETTINGS`, para a taxa da tela, que só a ROM concede;
  `SYSTEM_ALERT_WINDOW`, para o painel e o editor de toques, que a pessoa libera;
  as três do serviço que os mantém durante o jogo e `INTERNET`, só para
  capas. Fechar apps parados foi testado e tirado na 0.11.0: o firmware da AYN
  recusa ("Invalid packageName"). Sem `QUERY_ALL_PACKAGES` (visibilidade só via `<queries>`
  MAIN/LAUNCHER), sem root.
- Biblioteca real (`data/`): jogos Android instalados + ROMs das pastas que a
  pessoa adicionar em Ajustes (seletor do Android, só leitura, sem permissão de
  armazenamento). Espera uma subpasta por console (`snes`, `ps2`, `switch`…).
  O resultado fica em cache; só relê as pastas em "Atualizar biblioteca".
- Emuladores (`data/RomSystems.kt`): pacotes, ações e extras tirados das tabelas
  Android do ES-DE (MIT). Nenhum foi testado no Portal ainda. RetroArch precisa
  do core já baixado e de acesso aos arquivos.
- Ferramentas do jogo (`game/`): menu lateral, painel e editor de toques sobre o
  jogo, num serviço que só existe enquanto um jogo que os usa está aberto. O menu
  abre por toque na borda direita e nunca toma o foco, senão o jogo pausaria; por
  isso o R3 não o abre. Fora da ROM os números vêm direto do kernel, só leitura
  (`DeviceMeters`). Testado no Odin na 0.10.1, sobre o BOTW: o controle segue no jogo e o FPS não mudou.
- Visual (`ui/Cover.kt`, `ui/GamepadFocus.kt`, `ui/theme`): o fundo toma a cor do
  jogo selecionado, a partir de uma miniatura de 32 px já borrada, sem desfoque
  por quadro. Jogo sem capa ganha arte abstrata própria, desenhada pelo título.
  Fonte Figtree (SIL OFL 1.1, licença em `assets/`).
- Luz dos analógicos (`supervisor/StickLights.kt`): cor do jogo, do modo de energia ou a do menu
  da AYN, igual nos analógicos e nos detalhes do launcher (`LocalAccent`). Pede à Ponte 1.2, que grava
  `joystick_light_enabled` e `joystick_led_light_picker_color`; o `com.odin.settings` da AYN vigia essas
  chaves e acende as luzes (lido no APK dele, falta confirmar no Odin). A cor da pessoa volta ao escolher
  "Cor escolhida no Odin", e o que ela mudar no menu da AYN vence. Com um jogo aberto nada é gravado.
- Capas: `covers`/`images` dentro do console, `downloaded_media` do ES-DE, ou
  escolhida por jogo. Sem nenhuma dessas, busca pelo nome (`data/CoverMatch.kt`)
  no libretro-thumbnails (GitHub) e, para Switch e PS3, no GameTDB.com, cuja lista
  de nomes vai reduzida em `assets/covers`. O cartão vermelho da eShop é trocado pela caixa de outra região ou só pela arte (`data/ShopCover.kt`); a caixa do Hades II vem do LaunchBox. Nomes de grupo ("v-hades_ii", "hr-bprwa") viram o nome do jogo pela mesma lista, e sobras de sites saem (`RomFiles.tidy`); o arquivo não muda. Desliga em Ajustes; nada é baixado com
  um jogo aberto. Na dúvida o jogo fica sem capa, em vez de ganhar a errada.
- Telas (`ui/`): Início (recentes; abas Favoritos, Plataformas e Aplicativos),
  Biblioteca, Aplicativos, Energia, Configurações, busca e opções por item.
  `ui/Shell.kt` tem o que elas dividem: topo, rodapé, abas, linhas, perguntas e menu.
- Botões: A joga, B volta, X opções, Y busca, LB/RB troca de aba, Start abre o menu
  lateral, R3 abre o desempenho. No toque, segurar equivale a X.
- Jogo aberto: Home volta ao início do launcher e o jogo continua lá; "Voltar ao
  jogo" traz a mesma tarefa, sem recarregar a ROM. Começar de novo, ou abrir
  outra ROM no mesmo emulador, pede confirmação. O launcher não sabe se o
  Android fechou o jogo por falta de memória: nesse caso o emulador só reabre.
- Gamepad (`ui/GamepadFocus.kt`): direcional/analógico via busca de foco do
  Android, moldura branca sempre visível, A confirma, B volta ao mesmo cartão, LB/RB
  troca de aba. No LineageOS o controle embutido do Portal aparece como
  Xbox 360 (045e:028e). `GamepadNavigationTest` percorre as telas com esses
  botões na resolução do Portal; falta confirmar no aparelho.
- Modelo (`model/Models.kt`): modos Econômico/Balanceado/Performance/Ultra,
  jogos/apps/categorias — espelha `config/profiles.json`,
  `config/apps.json` e `config/presets.json` sem ler nem alterar esses
  arquivos em runtime.
- Supervisor (`supervisor/`): lista fechada de pedidos (estado, modo do console,
  abrir jogo, sair do jogo), sem comando shell, caminho, voltagem ou frequência
  livre. `OsSupervisorClient` fala com o `valhallad` na ROM e só mostra
  "ativado" quando ele confirma; `StubSupervisorClient` é a prévia fora dela.
  Detalhes em `../../docs/supervisor-no-sistema.md`.
- `data/InstalledAppsRepository.kt` — lista apps launchable e resolve
  intents de abertura; app ausente vira mensagem, nunca crash.
- Testes JVM (`app/src/test/`): navegação pelo controle, biblioteca, modos e
  `ValhallaOsTest`, que vai do botão ao nó de CPU/GPU com o `valhallad` real.
  Este último precisa da variável `VALHALLAD` com o caminho do binário.

## Build (máquina com JDK 17 + Android SDK 35)

Pré-requisitos: JDK 17, Android SDK com platform 35 e build-tools recentes,
Gradle 8.9+ apenas para gerar o wrapper uma vez (o `gradle-wrapper.jar`
não foi gerado no ambiente sem Java).

```bash
cd android/launcher

# 1) gerar o wrapper (uma vez; cria gradlew + gradle/wrapper/gradle-wrapper.jar)
gradle wrapper --gradle-version 8.9

# 2) apontar o SDK (ou exportar ANDROID_HOME)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # ajuste o caminho

# 3) compilar + testes unitários
./gradlew :app:testDebugUnitTest :app:assembleDebug

# APK: app/build/outputs/apk/debug/app-debug.apk
```

Instalar para testar (sem flash, sem trocar o launcher padrão à força):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
# abrir como app comum pela gaveta, ou: Configurações → Apps padrão →
# App da tela inicial → Valhalla OS (reversível a qualquer momento)
```

Validação estrutural sem JDK (qualquer máquina com Python 3.11+):

```bash
python3 scripts/validate_structure.py
```

## Próximos passos (fora deste skeleton)

1. Confirmar no Odin o controle embutido: direcional, analógico, A/B, LB/RB
   e os layouts Xbox e Nintendo.
2. Testar no Odin a abertura de cada emulador usado.
3. Conferir os modos de energia na ROM instalada (`../../rom/README.md`).

## Versão 0.6.0 em teste

O último jogo ocupa toda a faixa quando é o único recente. Para usar uma
arte panorâmica, coloque por exemplo `ps2/fanart/Exemplo (USA).webp` junto
à biblioteca de `ps2/Exemplo (USA).iso` e escolha **Atualizar biblioteca**.
A capa em `ps2/covers/Exemplo (USA).png` continua independente. A prioridade
dos fundos é `fanart`, `backgrounds`, `screenshots`, primeiro no console e
depois na pasta de mídia do ES-DE. São aceitos PNG, JPEG e WebP. Sem fundo
legível, o destaque usa uma paisagem desenhada no próprio launcher.

A busca prepara os nomes uma vez enquanto a página está aberta. A ordenação
só recalcula as chaves quando a lista de origem muda. Imagens são reduzidas
preservando a proporção, até 420 × 640 para capas e 1280 × 720 para fundos.
A memória reservada às imagens em cache tem limites separados, cerca de
24 MiB para capas e 6 MiB para fundos. Isso não limita o consumo do app inteiro.

A lista de emuladores ignora atividades privadas, desativadas ou que exigem
permissão ausente. Se o Android recusar a retomada de uma ROM, o launcher
avisa em vez de reiniciar o jogo sozinho. O teste `portalHomeFrames` grava
as imagens de inspeção em `app/build/portal/` durante a suíte do launcher.

## 0.7.0 · Painel de desempenho

Na tela do launcher, pressione o analógico direito (R3), toque em
**Desempenho** ou arraste a alça da borda direita para dentro. Feche com
B, R3, toque fora ou deslizando o painel para a direita. O Android pode
reservar a borda ao gesto de voltar. O atalho inferior continua disponível.

- No Android original, o painel mostra RAM, taxa da tela e informações da
  bateria fornecidas pelo Android. RAM em uso é o total menos a memória que
  o Android considera disponível, em GiB. A taxa da tela não mede FPS.
- Na ROM, o painel consulta o serviço em modo de leitura. Cada linha de
  frequência mostra o valor informado pelo driver e o teto, em MHz. O valor
  da CPU se refere ao grupo principal. Não é uma porcentagem de utilização.
  A temperatura do chip é a maior leitura suavizada dos sensores de CPU e GPU.
  A ventoinha usa a escala de 0 a 8 do Portal, sem conversão para RPM.
- Um traço indica leitura indisponível. Nenhum valor de demonstração é
  usado pelo aplicativo. Depois de cada consulta o painel espera dois
  segundos. A coleta para ao fechar o painel ou deixar o launcher.
- O painel não se sobrepõe a outros aplicativos. Voltar ao launcher via Home
  pode restaurar o perfil do console. Os valores vistos ali não descrevem
  necessariamente o jogo antes da troca de tela.
- O gráfico guarda as últimas 24 amostras de frequência em relação ao teto
  de cada leitura. As interrupções ficam em branco. Esse gráfico não mede
  utilização, FPS ou velocidade do jogo. O histórico fica na memória e
  recomeça ao reabrir o painel.
- `GalleryTest` e `ServiceGalleryTest` geram imagens de inspeção em
  `app/build/gallery`. A tela 19 usa um serviço simulado e números de
  teste. As capturas não são medições do aparelho.
