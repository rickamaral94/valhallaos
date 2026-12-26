# Valhalla OS — testes stress/fuzz 26/12/2026

| Suíte | Resultado | Tempo |
|---|---|---:|
| Python unit (43 testes) | PASS | 0.43s |
| Stress/fuzz/matriz OC+root+presets+frontend | PASS | 1.43s |
| Configs JSON (10 arquivos) | PASS | 0.55s |
| Tools validate/demo | PASS | 0.28s |
| Supervisor C++ build | PASS | 0.16s |
| Supervisor testes x50 repetido | PASS | 0.14s |
| Supervisor simulate matriz CLI | PASS | 0.07s |
| Frontend JS syntax + checks | PASS | 0.13s |
| Launcher estrutura | PASS | 0.07s |
| Kernel OPP CLI | PASS | 0.10s |
| **Total** | **PASS** | **3.35s** |

## Cobertura stress
- Matriz OC: 312.320 cenários (perfis×estágios×temp×bateria×carregador×opt-in×sensor×minutos), invariantes teto 3360/719, sem overvolt, gates.
- Fuzz OC 60.000 + root/allowlist 60.000 (seed 20261226), mutação presets 4.000/4.000 rejeitadas, apps 16 combinações, navegação espacial frontend 17.077 movimentos.
- Supervisor C++ 126 checks ×50 repetições + 30 cenários CLI.
- Correção: hero BOTW 90 Hz → 120 Hz (preset verificado).

## Limites
- Sem JDK/Android SDK nesta VM e sem gradlew: launcher só estrutura, APK não compilado.
- Sem hardware Odin/KVM: clock, sensor, fan, root e ganho reais não provados; tudo dry-run/simulação.
- Frontend sem navegador headless disponível: JS syntax + checks estáticos + fuzz da regra de navegação, não render real nesta rodada.

- Build limpo supervisor (cmake+compile+test): 9,24s (build da tabela era incremental).
