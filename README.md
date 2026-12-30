# Valhalla OS — Odin 2 Portal

**[Report for AYN, in English](docs/ayn-report.md)**

Transforma o AYN Odin 2 Portal num console: launcher próprio, feito para o controle, e um
serviço de energia, sobre a LineageOS 24 oficial (Android 17). Projeto independente, sem
vínculo com a AYN, a Qualcomm ou a LineageOS.

## Estado em 30/12/2026

**A 0.41.0 roda num Odin 2 Portal Pro.** Tudo o que foi medido vem desse único aparelho.

- Liga direto no launcher, com tela de bloqueio, menus, volume e botão de ligar próprios.
- Quatro modos de energia, gerais ou por jogo: Econômico (GPU até 401 MHz), Balanceado (550),
  Performance (680, o topo original) e Ultra (692, só por jogo).
- 692 MHz rende cerca de 1% a mais no jogo medido. De 700 para cima a GPU desaba neste aparelho.
- Ventoinha automática ou com curva própria, luzes dos analógicos, painel de desempenho,
  testador de controle, proteção da tela OLED e modo streaming.
- 160 testes automáticos do launcher: 154 passaram, 6 pulados, nenhuma falha.

**Falta testar:** bateria por hora, sessão longa com calor, todos os botões no testador, TV por
USB-C, atraso do streaming e a restauração completa da AYN.

## Instalar

Só para quem tem o firmware original da AYN **para o Portal**, sabe restaurá-lo e tem cópia dos
dados. A instalação apaga tudo. Passo a passo e volta: `rom/package/LEIA-ME.md`.

## Como testar as ferramentas do PC

```bash
cd valhallaos
python3 tools/profile_plan.py --profile ultra --battery 80 --temp-c 65 --opt-in
python3 tools/presets.py validate
python3 tools/system_plan.py --demo
python3 tools/apps_plan.py validate
python3 tools/apps_plan.py recommend --needs-play-store
python3 tools/root_plan.py validate
python3 tools/root_plan.py demo
python3 tools/ux_plan.py validate
python3 tools/ux_plan.py demo
python3 kernel/opp_patch.py validate kernel/examples/opp_inventory.example.json
python3 kernel/opp_patch.py generate kernel/examples/opp_inventory.example.json --stage all --out-dir /tmp/valhallaos-opp
python3 -m unittest discover -s tests -v
```

Exemplo de bloqueio esperado: Ultra com bateria baixa ou temperatura alta é rebaixado/bloqueado pela política.

## Documentos

- `docs/arquitetura.md` — camadas do fork e fronteiras de segurança.
- `docs/supervisor-no-sistema.md` — como um ajuste do launcher chega ao kernel.
- `rom/README.md` — como o Valhalla entra na árvore da LineageOS.
- `docs/perfis-e-overclock.md` — modos de energia, limites e regras térmicas.
- `docs/frontend.md` — UX do launcher exclusivo.
- `docs/turnip-e-medicao.md` — drivers por app e protocolo A/B.
- `docs/roadmap-riscos.md` — fases, gates e riscos.
- `docs/aplicativos-e-google.md` — seção Aplicativos e edições Full/Lite/microG, Play Store/Integrity e padrão recomendado.
- `docs/root-controlado.md` — KernelSU/Magisk, supervisor, allowlist,
  auditoria, rollback e riscos Play Integrity/segurança.
- `docs/ux-console.md` — compatibilidade/selo/fallback, biblioteca única,
  suspensão, saves, sistema leve/boot, OTA, controles e ajuda simples.
- `config/ux.json` + `tools/ux_plan.py` — política e lógica UX testável.
- `docs/melhorias.md` — preset verificado, overlay, suspensão, biblioteca,
  cache de shader, backup de saves e OTA/rollback.
- `config/presets.json` + `config/presets.schema.json` — presets BOTW
  (verified) e TOTK (candidate, baseline pendente), sem promessa de ganho.
- `config/overlay.json` / `config/system-features.json` — políticas.
- `config/apps.json` / `config/google-services.json` — catálogo de aplicativos e política Google.
- `frontend/index.html` — mock navegável da tela inicial (somente visual).
- `config/profiles.json` — fonte única dos perfis do protótipo.
- `kernel/` — plano de patch OPP (gerador/validador Python a partir de
  inventário JSON, templates DTS/config comentados, integração
  Lineage/kernel do Portal em `kernel/README.md`); exemplo sintético gera
  DRAFT, sem baixar kernel nem aplicar nada.

## Regra inegociável

Sem pacote stock oficial da AYN + procedimento de restauração confirmado + backup verificado, **não há flash**. Overclock também não entra em build pública antes de medição térmica repetida no aparelho do dono.

## Avaliação por outros agentes

Comece por `docs/arquitetura.md`, `docs/roadmap-riscos.md` e `docs/perfis-e-overclock.md`. Rode os testes acima e critique especialmente: segurança do supervisor/root, gates térmicos do overclock, viabilidade do fork LineageOS `odin2portal`, launcher Android e caminho de restauração stock. Não proponha flash sem backup verificado e firmware stock oficial da AYN.
