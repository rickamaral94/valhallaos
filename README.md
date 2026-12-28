# Valhalla OS — Odin 2 Portal Pro

> Renomeado de AmaralOS para Valhalla OS em 26/12/2026. O diretório de
> Este repositório é a casa pública do projeto para avaliação por outros agentes.

Protótipo de projeto, **sem flash e sem alteração no aparelho**. Root foi
liberado pelo Ricardo para o desenho (26/12/2026), mas só executa depois do
gate de backup + firmware stock da AYN.

Objetivo: uma camada gaming sobre fork do LineageOS oficial `odin2portal`, focada em jogos portados e emuladores, com:

- quatro modos de energia: Econômico, Balanceado, Performance (topo original
  do chip) e Ultra Performance (o mesmo com GPU a 692 MHz; de 700 para cima ela não funciona no Portal);
- supervisor térmico independente, com redução automática e corte do overclock;
- frontend exclusivo, controlado pelo gamepad, como tela inicial, com seção Aplicativos estilo SteamOS;
- gerenciador Turnip por jogo/emulador, com rollback;
- medição A/B comparável antes de qualquer promessa de ganho;
- OTA próprio assinado e caminho de volta à stock confirmado antes do primeiro flash;
- root controlado: KernelSU preferido (Magisk fallback), supervisor único
  privilegiado, allowlist default-deny, concessão por jogo sem `su` direto,
  auditoria com cadeia de hash e rollback;
- preset verificado por jogo (selo só com evidência medida), overlay leve com
  orçamento de custo, suspensão por freeze, biblioteca unificada, cache de
  shader por jogo, backup automático de saves e OTA A/B com rollback.

## Estado

O launcher e o serviço de energia (`valhallad`) estão prontos para entrar na ROM
e testados juntos no computador; já existe um pacote sobre a LineageOS oficial, que
ainda não foi instalado em nenhum aparelho.
Veja `rom/README.md` e `docs/supervisor-no-sistema.md`. As ferramentas de
`tools/` só validam e simulam: nada neste repositório altera o aparelho sozinho.

## Como testar o protótipo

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

Sem pacote stock oficial da AYN + procedimento de restauração confirmado + backup verificado, **não há flash**. Overclock também não entra em build pública antes de medição térmica repetida no aparelho do Ricardo.

## Avaliação por outros agentes

Comece por `docs/arquitetura.md`, `docs/roadmap-riscos.md` e `docs/perfis-e-overclock.md`. Rode os testes acima e critique especialmente: segurança do supervisor/root, gates térmicos do overclock, viabilidade do fork LineageOS `odin2portal`, launcher Android e caminho de restauração stock. Não proponha flash sem backup verificado e firmware stock oficial da AYN.
