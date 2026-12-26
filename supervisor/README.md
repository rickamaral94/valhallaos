# valhalla-supervisor (nativo C++)

Supervisor privilegiado do Valhalla OS em C++17, sem dependências externas.
Espelha `../config/profiles.json`, `../config/root.json`,
`../docs/perfis-e-overclock.md` e `../docs/root-controlado.md`.

**Estado: simulação.** Nada aqui escreve no aparelho. A CLI só simula;
o backend Linux nasce em dry-run e a escrita real nem é compilada por
padrão. Execução de verdade continua atrás do gate backup verificado +
firmware stock oficial da AYN + restauração confirmada.

## Peças

| Arquivo | Papel |
|---|---|
| `include/valhalla/policy.hpp` + `src/policy.cpp` | Policy engine puro (sem I/O): perfis Eco/Balanceado/Performance/Overclock, estágios OC0–OC4 (3.200/680 → 3.360/719 MHz, sem overvolt na v1), gates térmicos de entrada/execução (suave 78 °C desce estágio, duro 82 °C rollback stock, abort 85 °C Balanceado + fan 100%, sensor inválido = fallback Balanceado), bateria/carregador/opt-in |
| `include/valhalla/allowlist.hpp` + `src/allowlist.cpp` | Allowlist default-deny de operações; denylist (shell/sysfs arbitrário, voltagem v1, relock, SELinux permissivo, desligar proteção térmica) negada até para o supervisor; settings só pede; jogo só com concessão de escopo confirmada e não expirada, nunca `su` direto; execução real exige gate backup+stock, simulação é sempre `simulation_only` |
| `include/valhalla/audit.hpp` + `src/audit.cpp` | Auditoria com cadeia de hash SHA-256 (implementação própria em `src/sha256.cpp`): timestamp, pacote, UID, operação, jogo, valor antigo/novo, resultado e motivo; `verify()` detecta edição, remoção e reordenação |
| `include/valhalla/backend.hpp` + `src/backend.cpp` | Backend sysfs abstrato por nós lógicos. `FakeBackend` em memória (registra escritas, injeta falha). `LinuxSysfsBackend` dry-run por padrão: registra a intenção e não toca em nada |
| `include/valhalla/supervisor.hpp` + `src/supervisor.cpp` | Orquestra allowlist → policy → escritas no backend, auditando decisão e cada escrita; pedido negado não escreve nada (mas é auditado); OC bloqueado/rollback aplica o plano seguro efetivo; falha de backend no meio do plano cai para Balanceado + fan 100% |
| `src/main.cpp` | CLI de simulação (JSON na saída) |
| `tests/test_supervisor.cpp` | Testes C++ sem framework externo |

Os caminhos de nó (`valhalla/cpu_prime_max_khz` etc.) são um mapeamento
lógico provisório sob a raiz configurada — **não** são caminhos reais do
Odin 2 Portal. Os nós reais vêm do inventário read-only do aparelho,
nunca chutados (ver `../docs/arquitetura.md`).

## Escrita real: três trancas

Uma escrita real no `LinuxSysfsBackend` exige **todas**:

1. build com `-DVALHALLA_ALLOW_SYSFS_WRITE=ON` (padrão **OFF**; sem a flag,
   a escrita é negada antes de abrir qualquer arquivo);
2. `dry_run=false` explícito no código chamador (a CLI nunca faz isso e
   nem tem flag `--real-write` — ela recusa);
3. gate file existente no caminho configurado.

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
# Overclock OC4 dentro dos gates
./build/valhalla-supervisor simulate --profile overclock --battery 80 \
  --temp-c 65 --charging --opt-in --stage oc4-max

# Bloqueio esperado: OC sem carregador -> Performance stock, exit 2
./build/valhalla-supervisor simulate --profile overclock --battery 80 \
  --temp-c 65 --opt-in --stage oc4-max

# Gate térmico em execução: 78 °C desce de oc4-max para oc3
./build/valhalla-supervisor simulate --profile overclock --battery 80 \
  --temp-c 78 --charging --opt-in --stage oc4-max --minutes 10

# Allowlist: jogo sem concessão / operação da denylist
./build/valhalla-supervisor simulate --profile overclock --battery 80 \
  --temp-c 65 --charging --opt-in --package com.exemplo.jogo
./build/valhalla-supervisor simulate --operation voltage_write_v1

./build/valhalla-supervisor profiles
./build/valhalla-supervisor stages
```

Exit codes: `0` permitido, `2` negado pela allowlist ou OC bloqueado
(o plano seguro é simulado mesmo assim), `3` falha de backend, `64` uso.

## Pendências antes de qualquer uso no aparelho

- Inventário read-only dos nós reais (OPP CPU/GPU, fan, thermal, refresh)
  e mapeamento nó lógico → caminho real, revisado.
- Transporte IPC frontend/settings → supervisor (Binder/socket) com
  identidade do chamador (UID/pacote) vinda do kernel, não do cliente.
- Persistência da auditoria (arquivo append-only, retenção 90 dias,
  exportação) e watchdog de verdade.
- Cross-compile Android/Lineage (Soong/CMake toolchain) e política
  SELinux do domínio do supervisor.
