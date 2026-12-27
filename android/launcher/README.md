# Valhalla Launcher — Android (Kotlin/Compose)

Launcher real (não mock HTML) do Valhalla OS para o Odin 2 Portal: tela inicial
estilo SteamOS, controlada por gamepad, com biblioteca de jogos, seção
Aplicativos e detalhe por jogo/app com modo de energia pedido ao
supervisor.

**Estado:** a 0.8.0 (painel, curva da ventoinha, turbo, toques, TV) compila; os
testes JVM/Robolectric ainda não rodaram com ela. Na 0.5.0 passavam, incluindo a
navegação só com o controle. Ainda não foi executado em um Odin. Na ROM Valhalla os modos
de energia são aplicados pelo serviço `valhallad`; em qualquer outra são prévia.

## O que tem

- `settings.gradle.kts` / `build.gradle.kts` / `app/build.gradle.kts` —
  Gradle Kotlin DSL, versões pinadas em `gradle/libs.versions.toml`
  (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01), compile/target SDK 35,
  minSdk 29, Java 17.
- `app/src/main/AndroidManifest.xml` — `MainActivity` como HOME/DEFAULT e
  também LAUNCHER (testável como app comum na stock). Permissões:
  `WRITE_SETTINGS`, para a taxa da tela, que só a ROM concede;
  `SYSTEM_ALERT_WINDOW`, para o painel e o editor de toques, que a pessoa libera;
  e as três do serviço que os mantém durante o jogo. Sem INTERNET, sem `QUERY_ALL_PACKAGES` (visibilidade só via `<queries>`
  MAIN/LAUNCHER), sem root.
- Biblioteca real (`data/`): jogos Android instalados + ROMs das pastas que a
  pessoa adicionar em Ajustes (seletor do Android, só leitura, sem permissão de
  armazenamento). Espera uma subpasta por console (`snes`, `ps2`, `switch`…).
  O resultado fica em cache; só relê as pastas em "Atualizar biblioteca".
- Emuladores (`data/RomSystems.kt`): pacotes, ações e extras tirados das tabelas
  Android do ES-DE (MIT). Nenhum foi testado no Portal ainda. RetroArch precisa
  do core já baixado e de acesso aos arquivos.
- Ferramentas do jogo (`game/`): painel e editor de toques sobre o jogo, num
  serviço que só existe enquanto um jogo que os usa está aberto.
- Visual (`ui/Cover.kt`, `ui/GamepadFocus.kt`, `ui/theme`): o fundo toma a cor do
  jogo selecionado, a partir de uma miniatura de 32 px já borrada, sem desfoque
  por quadro. Jogo sem capa ganha arte abstrata própria, desenhada pelo título.
  Fonte Figtree (SIL OFL 1.1, licença em `assets/`).
- Capas: `covers`/`images` dentro do console, `downloaded_media` do ES-DE, ou
  escolhida por jogo. Sem internet: o launcher não baixa capas.
- Telas (`ui/`): Jogos (continuar, filtros por console, favoritos), Aplicativos,
  Energia, Ajustes, busca e opções por item com os quatro modos de energia.
- Botões: A joga, B volta, X opções, Y busca, LB/RB troca de seção. No toque,
  segurar equivale a X.
- Jogo aberto: Home volta ao início do launcher e o jogo continua lá; "Voltar ao
  jogo" traz a mesma tarefa, sem recarregar a ROM. Começar de novo, ou abrir
  outra ROM no mesmo emulador, pede confirmação. O launcher não sabe se o
  Android fechou o jogo por falta de memória: nesse caso o emulador só reabre.
- Gamepad (`ui/GamepadFocus.kt`): direcional/analógico via busca de foco do
  Android, anel sempre visível, A confirma, B volta ao mesmo cartão, LB/RB
  troca de seção. No LineageOS o controle embutido do Portal aparece como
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
