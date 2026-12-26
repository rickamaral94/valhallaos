# Kernel/OPP — plano de patch Valhalla OS v1 (Odin 2 Portal Pro)

Código offline/dry-run. **Nada aqui baixa kernel, escreve no aparelho ou
aplica patch.** O objetivo é deixar pronto o caminho revisável para os
estágios de overclock sem overvolt, a partir de um inventário real de OPPs:

| Estágio | CPU prime (X3) | GPU (Adreno 740) |
|---|---:|---:|
| stock | 3.200 MHz | 680 MHz |
| OC1 | 3.240 MHz | 692 MHz |
| OC2 | 3.280 MHz | 704 MHz |
| OC3 | 3.320 MHz | 712 MHz |
| OC4-max (teto) | 3.360 MHz | 719 MHz |

Regras duras (validadas em código, `opp_patch.py`):

- teto 3.360/719 MHz — clock acima é rejeitado, no inventário e no estágio;
- **sem overvolt**: o OPP novo herda exatamente a voltagem/corner do OPP
  stock máximo (3.200/680). Inventário pedindo voltagem maior acima do
  stock, voltagem não monotônica ou sem voltagem comparável é rejeitado;
- só prime + GPU sobem; performance (2.800) e eficiência (2.000) ficam stock;
- labels DTS, voltagens e bus da GPU vêm do inventário medido, nunca
  chutados. Inventário de exemplo gera saída **DRAFT — NÃO APLICAR**.

> **Plano atual da GPU:** `for-galaxy/`, feito contra a árvore real do Portal.
> O gerador abaixo é anterior a ela: seu nível de GPU herda um corner baixo
> demais para 719 MHz, e seu OPP de CPU não deve ter efeito.

## Arquivos

- `opp_patch.py` — validador + gerador (CLI `validate` / `generate`).
- `opp_inventory.schema.json` — formato do inventário (o validador é a
  autoridade; o schema documenta).
- `examples/opp_inventory.example.json` — exemplo **sintético** (voltagens,
  labels e bus inventados só para o formato). Serve para testar o gerador;
  `--require-measured` recusa esse arquivo.
- `templates/valhallaos-opp-overlay.dtsi.in` — template DTS comentado
  (OPP CPU `opp-hz`/`opp-microvolt` + pwrlevel KGSL).
- `templates/valhallaos-opp.config.in` — config fragment comentado. Não
  existe símbolo Kconfig "ligar overclock": o fragmento registra o estágio
  e lista símbolos para **conferir** na `.config` real, sem forçar nada.
- Saída por estágio: `.dtsi`, `.config`, `.patch` (diff unificado, caminho
  a ajustar para a árvore real) e `.manifest.json` (clocks, voltagem
  herdada, hash do inventário, bloqueios e gates).

## Uso

```bash
cd ~/workspace/amaralos-odin2portal
python3 kernel/opp_patch.py validate kernel/examples/opp_inventory.example.json
python3 kernel/opp_patch.py generate kernel/examples/opp_inventory.example.json \
  --stage all --out-dir /tmp/valhallaos-opp
# Com inventário real medido:
python3 kernel/opp_patch.py generate meu-inventario.json --stage oc1 \
  --out-dir /tmp/valhallaos-opp --require-measured
python3 -m unittest tests.test_kernel_opp -v
```

## Inventário real (read-only, antes de qualquer patch)

Coletar do Portal sem escrever nada (root só se já existir pelo gate do
projeto; leitura de sysfs/device-tree não altera clock):

```bash
# Clocks disponíveis por policy/cluster e GPU (conferir caminhos no aparelho)
cat /sys/devices/system/cpu/cpufreq/policy*/scaling_available_frequencies
cat /sys/class/kgsl/kgsl-3d0/gpu_available_frequencies
uname -r   # kernel_release do inventário
```

A voltagem/corner por OPP e os labels DTS **não** saem de forma confiável
só do sysfs: vêm da árvore de kernel/device tree do Portal (DTS/DTBO que o
LineageOS `odin2portal` usa) cruzada com o DTB do aparelho. Registrar no
inventário: `provenance.source` (comando/arquivo), `captured_at`,
`kernel_release` e, se possível, `dtb_sha256`. Sem isso, o gerador trata
como não medido.

## Integração Lineage/kernel do Portal (quando os gates abrirem)

1. **Gate zero do projeto**: backup verificado + firmware stock oficial da
   AYN + restauração confirmada. Sem isso, não há flash — nem de DTBO.
2. Localizar na device tree `odin2portal` qual árvore de kernel ela aponta
   (`TARGET_KERNEL_SOURCE`/equivalente no `BoardConfig`) e onde vivem os
   DTS do SM8550/Portal nessa árvore. Não assumir caminho de outro aparelho.
3. **Confirmar o mecanismo real de clock antes de acreditar no DTS**:
   - CPU SM8550 pode usar cpufreq-hw, com a tabela no hardware/firmware —
     nesse caso um OPP novo no DTS pode não mudar clock nenhum. Provar na
     árvore real qual binding manda no prime.
   - GPU/KGSL: conferir o binding `qcom,gpu-pwrlevel` da árvore, a ordem
     dos `reg`, os campos de bus e onde freq→corner de voltagem é mapeado
     (CPR/RPMh). O mapeamento do estágio tem de apontar para o **mesmo**
     corner do pwrlevel stock máximo.
   - Se qualquer estágio exigir subir corner/voltagem para existir ou
     ficar estável, ele não entra na v1. Sem overvolt é regra, não meta.
4. Aplicar **um estágio por vez** (OC1 → OC2 → OC3 → OC4-max), como overlay
   DTBO ou patch na árvore — o que a árvore real suportar —, compilar com
   `dtc` contra a árvore real e revisar o diff gerado (`.patch`) antes.
5. Build Lineage limpo primeiro (sem OC) como baseline; OC entra depois,
   atrás do supervisor térmico e dos gates de `docs/perfis-e-overclock.md`
   (carregador, bateria ≥40%, início ≤70 °C, rollback stock a 82/85 °C).
6. Validar sustentado (15/30 min, A/B Stock/OC) antes de promover estágio;
   pico de 60 s não promove. Crash/artefato rejeita o estágio neste aparelho.
7. Rollback sempre para stock conhecido (3.200/680) e, em último caso,
   restauração stock da AYN do gate zero. Nunca relockar bootloader sem
   suporte confirmado a chave AVB customizada.

## Limites honestos

- Este plano não prova que 3.360/719 MHz é estável no silício do Ricardo
  sem overvolt — só garante que, se for tentado, será sem subir voltagem,
  por etapas, com rollback. Estabilidade é medição no aparelho.
- O `.patch` gerado usa caminho genérico
  (`arch/arm64/boot/dts/qcom/...`) marcado para ajustar; a árvore real do
  Portal decide o caminho e se overlay DTBO é o veículo certo.
- `reg` do pwrlevel GPU sai como placeholder de índice a ajustar para o
  próximo livre na ordem que o binding espera.
