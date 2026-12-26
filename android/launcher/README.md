# Valhalla Launcher — skeleton Android (Kotlin/Compose)

Launcher real (não mock HTML) do Valhalla OS para o Odin 2 Portal: tela inicial
estilo SteamOS, controlada por gamepad, com biblioteca de jogos, seção
Aplicativos e detalhe por jogo/app com perfil e solicitação de overclock ao
supervisor.

**Estado: skeleton compilável por construção, ainda não compilado.** O
ambiente onde ele foi escrito não tem JDK nem Android SDK, e nenhum SDK
pesado foi baixado. A validação feita aqui é estrutural
(`scripts/validate_structure.py`). A primeira compilação de verdade é o
passo abaixo, numa máquina com JDK 17 + Android SDK 35.

## O que tem

- `settings.gradle.kts` / `build.gradle.kts` / `app/build.gradle.kts` —
  Gradle Kotlin DSL, versões pinadas em `gradle/libs.versions.toml`
  (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01), compile/target SDK 35,
  minSdk 29, Java 17.
- `app/src/main/AndroidManifest.xml` — `MainActivity` como HOME/DEFAULT e
  também LAUNCHER (testável como app comum na stock). **Nenhuma permissão**:
  sem INTERNET, sem `QUERY_ALL_PACKAGES` (visibilidade só via `<queries>`
  MAIN/LAUNCHER), sem root.
- UI Compose (`ui/ValhallaLauncherApp.kt`): barra de estado, trilho
  Jogos/Aplicativos, home com hero "Continuar jogando" + fileira de
  biblioteca, Aplicativos por categoria (espelhando `config/apps.json`) e
  tela de detalhe com perfil/refresh/Turnip, seletor de etapa OC
  (Stock–OC4, 3.200/680 → 3.360/719 MHz) e confirmação explícita por jogo.
- Gamepad (`ui/GamepadFocus.kt`): D-pad/analógico via focus search do
  Compose, anel de foco sempre visível, A confirma, B volta, LB/RB troca de
  seção, foco inicial no hero. Toque também funciona.
- Modelo (`model/Models.kt`): perfis Eco/Balanceado/Performance/Overclock,
  etapas OC, jogos/apps/categorias — espelha `config/profiles.json`,
  `config/apps.json` e `config/presets.json` sem ler nem alterar esses
  arquivos em runtime.
- Supervisor (`supervisor/`): contrato fechado e seguro —
  `SupervisorRequest` é sealed com apenas aplicar perfil, pedir etapa OC,
  liberar sessão e consultar estado. Não existe comando shell, caminho
  sysfs, voltagem ou frequência arbitrária no protocolo. `OcGate` aplica os
  gates de entrada (carregando, bateria ≥ 40%, temperatura ≤ 70 °C, opt-in
  explícito, sensor válido). `StubSupervisorClient` valida igual ao
  supervisor real especificado, mas **não executa nada** e marca o estado
  como simulado (UI mostra MOCK).
- `data/InstalledAppsRepository.kt` — lista apps launchable e resolve
  intents de abertura; app ausente vira mensagem, nunca crash.
- Testes JVM (`app/src/test/.../SupervisorStubTest.kt`) — gates de OC,
  default-deny do stub e retorno ao stock ao sair do perfil OC.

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

1. Primeira compilação + ajustes que ela pedir; teste de foco/gamepad no
   Odin (D-pad, A/B, LB/RB) e do anel de foco.
2. Ícone do app (hoje sem `android:icon` — usa o padrão do sistema) e capas
   reais da biblioteca.
3. Biblioteca real: varredura de ports/emuladores + "Todos os aplicativos"
   usando `InstalledAppsRepository`, persistência de perfil por jogo.
4. Supervisor de verdade: serviço bound/AIDL no componente privilegiado,
   permissão de assinatura + checagem de UID, auditoria por concessão —
   trocando só a instância em `MainActivity` (`StubSupervisorClient` →
   cliente Binder), sem mudar a UI. Só depois do gate backup + stock AYN
   descrito no README da raiz do projeto.
