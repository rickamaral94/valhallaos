# valhalla-supervisor (nativo C++)

Supervisor privilegiado do Valhalla OS em C++17, sem dependências externas.
Espelha `../config/profiles.json`, `../config/root.json`,
`../docs/perfis-e-overclock.md` e `../docs/root-controlado.md`.

**Estado:** `valhallad` é o serviço do sistema da ROM e escreve nos nós reais do
Portal; ainda não rodou no aparelho. A CLI `valhalla-supervisor` só simula.
Como ele se liga ao launcher: `../docs/supervisor-no-sistema.md`. Como entra na
ROM, com o gate de backup + stock AYN: `../rom/README.md`.

## Peças

| Arquivo | Papel |
|---|---|
| `include/valhalla/policy.hpp` + `src/policy.cpp` | Policy engine puro (sem I/O): os quatro modos de energia, gates do Ultra, limites térmicos, bateria e sensor |
| `include/valhalla/allowlist.hpp` + `src/allowlist.cpp` | Allowlist default-deny de operações; denylist (shell/sysfs arbitrário, voltagem v1, relock, SELinux permissivo, desligar proteção térmica) negada até para o supervisor; settings e launcher só pedem; jogo só com concessão de escopo confirmada e não expirada, nunca `su` direto; execução real exige gate backup+stock, simulação é sempre `simulation_only` |
| `include/valhalla/audit.hpp` + `src/audit.cpp` | Auditoria com cadeia de hash SHA-256 (implementação própria em `src/sha256.cpp`): timestamp, pacote, UID, operação, jogo, valor antigo/novo, resultado e motivo; `verify()` detecta edição, remoção e reordenação |
| `include/valhalla/backend.hpp` + `src/backend.cpp` | Backend sysfs abstrato por nós lógicos. `FakeBackend` em memória (registra escritas, injeta falha). `LinuxSysfsBackend` dry-run por padrão: registra a intenção e não toca em nada |
| `include/valhalla/supervisor.hpp` + `src/supervisor.cpp` | Orquestra allowlist → policy → escritas no backend, auditando decisão e cada escrita; pedido negado não escreve nada (mas é auditado); Ultra bloqueado/rollback aplica o plano seguro efetivo; falha de backend no meio do plano cai para Balanceado + fan 100% |
| `include/valhalla/portal_backend.hpp` + `src/portal_backend.cpp` | Nós reais do Odin 2 Portal: acha CPU, GPU, ventoinha e sensores, escreve e relê |
| `include/valhalla/daemon.hpp` + `src/daemon.cpp` | Lógica do serviço: modo do console, sessão de jogo, laço térmico, respostas |
| `src/valhallad.cpp`, `valhallad.rc`, `Android.bp` | Processo, socket, estado e auditoria em disco; entrada na ROM |
| `include/valhalla/input_map.hpp` + `src/input_map.cpp` | Turbo e toque mapeado: só regras, sem aparelho |
| `src/valhalla_input.cpp`, `valhalla-input.rc`, `Valhalla_Touch.idc` | Processo que segura o controle e cria o controle e a tela de toque virtuais |
| `src/main.cpp` | CLI de simulação (JSON na saída) |
| `tests/test_supervisor.cpp` | Testes C++ sem framework externo |
| `tests/test_parity.py` | Compara C++ com `config/profiles.json` e `tools/profile_plan.py` |

### Regras de segurança

- **Emergência nunca sobe o teto.** Abort, sensor inválido e falha de backend
  usam Balanceado, ou o próprio perfil se ele já for menor (Eco).
- **Fan primeiro.** É a primeira escrita de todo plano; o plano de fallback
  tenta todos os nós mesmo que algum falhe.
- **Simulação não alcança backend real.** `simulation=true` com backend que
  escreve é negado e auditado.
- **Identidade.** O supervisor precisa de UID 0 ou 1000. Os demais pacotes, em
  execução real, precisam de `package_uid` (PackageManager) igual ao `uid`.
- **Concessão de jogo** vale enquanto a sessão está ativa ou, se temporária,
  por no máximo 15 minutos.
- **Ultra com memória** (`PolicyState`, do supervisor, não do cliente): depois
  de cair por bateria ou falha, só volta em nova sessão. O calor não tira o
  Ultra: a proteção (`HeatGuard`) baixa tetos em degraus e os devolve.

Os caminhos de nó (`valhalla/cpu_prime_max_khz` etc.) são um mapeamento
lógico da simulação. Os nós reais estão em `portal_backend.cpp`, tirados das
fontes da LineageOS para o Portal.

## Escrita real: três trancas

Uma escrita real no `LinuxSysfsBackend` exige **todas** (o `valhallad` usa o
`PortalBackend`: a tranca dele é a ROM só compilar com o gate confirmado):

1. build com `-DVALHALLA_ALLOW_SYSFS_WRITE=ON` (padrão **OFF**; sem a flag,
   a escrita é negada antes de abrir qualquer arquivo);
2. `dry_run=false` explícito no código chamador (a CLI nunca faz isso e
   nem tem flag `--real-write` — ela recusa);
3. gate file existente no caminho configurado.

O alvo de teste `valhalla-supervisor-realwrite-tests` é a única exceção à
tranca 1: compila a escrita real, mas só escreve em diretório temporário.

Além disso há guarda de path traversal: caminho absoluto ou com `..` é
rejeitado e o caminho resolvido precisa ficar sob a raiz configurada.

## Build e testes

```bash
cd supervisor
cmake -S . -B build
cmake --build build -j
ctest --test-dir build --output-on-failure
```

## CLI de simulação

```bash
# Ultra dentro dos gates
./build/valhalla-supervisor simulate --profile ultra --battery 80 \
  --temp-c 65 --opt-in

# Bloqueio esperado: Ultra com bateria baixa -> Performance, exit 2
./build/valhalla-supervisor simulate --profile ultra --battery 19 \
  --temp-c 65 --opt-in

# Em execução: processador quente, primeiro degrau da proteção, plano Firme
./build/valhalla-supervisor simulate --profile ultra --battery 80 \
  --temp-c 91 --opt-in --minutes 10 --cpu-step 1 --cpu-plan 4

# Allowlist: jogo sem concessão / operação da denylist
./build/valhalla-supervisor simulate --profile ultra --battery 80 \
  --temp-c 65 --opt-in --package com.exemplo.jogo
./build/valhalla-supervisor simulate --operation voltage_write_v1

./build/valhalla-supervisor profiles
```

Exit codes: `0` permitido, `2` negado pela allowlist ou Ultra bloqueado
(o plano seguro é simulado mesmo assim), `3` falha de backend, `64` uso.

## Pendências

- Rodar no aparelho: medir limites térmicos, ventoinha e estabilidade do Ultra.
- Congelar apps em segundo plano e Turnip por jogo: ainda não existem.
- Exportar a auditoria pelo launcher.
