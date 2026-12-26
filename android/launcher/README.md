# Valhalla Launcher — Android (Kotlin/Compose)

Launcher real (não mock HTML) do Valhalla OS para o Odin 2 Portal: tela inicial
estilo SteamOS, controlada por gamepad, com biblioteca de jogos, seção
Aplicativos e detalhe por jogo/app com modo de energia pedido ao
supervisor.

**Estado:** compila, e os testes JVM/Robolectric passam, incluindo a navegação
só com o controle. Ainda não foi executado em um Odin. Os modos de energia são
prévia: só mudam o aparelho quando o supervisor existir na ROM.

## O que tem

- `settings.gradle.kts` / `build.gradle.kts` / `app/build.gradle.kts` —
  Gradle Kotlin DSL, versões pinadas em `gradle/libs.versions.toml`
  (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01), compile/target SDK 35,
  minSdk 29, Java 17.
- `app/src/main/AndroidManifest.xml` — `MainActivity` como HOME/DEFAULT e
  também LAUNCHER (testável como app comum na stock). **Nenhuma permissão**:
  sem INTERNET, sem `QUERY_ALL_PACKAGES` (visibilidade só via `<queries>`
  MAIN/LAUNCHER), sem root.
- Biblioteca real (`data/`): jogos Android instalados + ROMs das pastas que a
  pessoa adicionar em Ajustes (seletor do Android, só leitura, sem permissão de
  armazenamento). Espera uma subpasta por console (`snes`, `ps2`, `switch`…).
  O resultado fica em cache; só relê as pastas em "Atualizar biblioteca".
- Emuladores (`data/RomSystems.kt`): pacotes, ações e extras tirados das tabelas
  Android do ES-DE (MIT). Nenhum foi testado no Portal ainda. RetroArch precisa
  do core já baixado e de acesso aos arquivos.
- Capas: `covers`/`images` dentro do console, `downloaded_media` do ES-DE, ou
  escolhida por jogo. Sem internet: o launcher não baixa capas.
- Telas (`ui/`): Jogos (continuar, filtros por console, favoritos), Aplicativos,
  Ajustes, busca e opções por item com os quatro modos de energia (prévia).
- Botões: A joga, B volta, X opções, Y busca, LB/RB troca de seção. No toque,
  segurar equivale a X.
- Gamepad (`ui/GamepadFocus.kt`): direcional/analógico via busca de foco do
  Android, anel sempre visível, A confirma, B volta ao mesmo cartão, LB/RB
  troca de seção. No LineageOS o controle embutido do Portal aparece como
  Xbox 360 (045e:028e). `GamepadNavigationTest` percorre as telas com esses
  botões na resolução do Portal; falta confirmar no aparelho.
- Modelo (`model/Models.kt`): modos Econômico/Balanceado/Performance/Ultra,
  jogos/apps/categorias — espelha `config/profiles.json`,
  `config/apps.json` e `config/presets.json` sem ler nem alterar esses
  arquivos em runtime.
- Supervisor (`supervisor/`): contrato fechado e seguro —
  `SupervisorRequest` é sealed com apenas aplicar modo,
  liberar sessão e consultar estado. Não existe comando shell, caminho
  sysfs, voltagem ou frequência arbitrária no protocolo. `UltraGate` aplica os
  gates de entrada (bateria ≥ 40%, temperatura ≤ 70 °C, opt-in
  explícito, sensor válido). `StubSupervisorClient` valida igual ao
  supervisor real especificado, mas **não executa nada** e marca o estado
  como simulado (UI mostra MOCK).
- `data/InstalledAppsRepository.kt` — lista apps launchable e resolve
  intents de abertura; app ausente vira mensagem, nunca crash.
- Testes JVM (`app/src/test/.../SupervisorStubTest.kt`) — gates do Ultra,
  default-deny do stub e taxas de tela por modo.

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
3. Guardar o modo de energia por jogo quando o supervisor existir.
4. Supervisor de verdade: serviço bound/AIDL no componente privilegiado,
   permissão de assinatura + checagem de UID, auditoria por concessão —
   trocando só a instância em `MainActivity` (`StubSupervisorClient` →
   cliente Binder), sem mudar a UI. Só depois do gate backup + stock AYN
   descrito no README da raiz do projeto.
