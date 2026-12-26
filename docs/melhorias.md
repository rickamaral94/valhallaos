# Valhalla OS — melhorias (26/12/2026)

Pedido do Ricardo: preset verificado por jogo, overlay leve, suspensão
instantânea, biblioteca unificada, cache de shader, backup de saves e OTA
com rollback. Tudo aqui é protótipo/desenho seguro: **sem flash, sem root,
sem escrever no aparelho**. Ganho nenhum é prometido sem A/B comparável.

## 1. Preset verificado por jogo

- Schema: `config/presets.schema.json`; exemplos: `config/presets.json`;
  validador: `tools/presets.py` (`validate|list|show`).
- Um preset amarra: perfil, refresh, frame cap, resolução interna, teto de
  watts (opcional, medido), Turnip (canal + sha256 quando custom, com
  rollback), overlay, cache de shader, suspensão e backup de save.
- **Selo `verified` exige evidência**: aparelho, data e método de medição.
  `gain_claim` é sempre `null` no protótipo — ganho só nasce de A/B
  registrado, nunca de opinião.
- Exemplos honestos:
  - **BOTW `verified`**: 40 fps nativos medidos, resolução 80% (−2,46 ms de
    GPU em câmera fixa), Turnip Amaral 19.2. Não é promessa de 60 fps.
  - **TOTK `candidate`**: baseline da valhalla.31 ainda pendente; nenhum
    ajuste promovido sem o log câmera fixa do Ricardo.
- No frontend: selo **✓ Preset verificado** (ou **Candidato**) no hero e no
  painel do jogo, com um toque para aplicar.

## 2. Overlay leve

- Config: `config/overlay.json`. Modos `off/minimal/full`; minimal mostra
  FPS, frametime, GPU ms, temperatura e bateria a 2 Hz.
- **Orçamento de custo**: ≤2% de um núcleo e ≤0,2 ms de frametime; se
  passar, degrada sozinho (full→minimal→off). Telemetria detalhada é
  opt-in, nunca padrão pesado.
- No mock: tecla **O** (ou botão no painel) liga/desliga o overlay sobre a
  tela, com valores simulados rotulados como mock.

## 3. Suspensão instantânea por jogo

- Política em `config/system-features.json` + `tools/system_plan.py`:
  freeze sem matar o jogo, meta de retomada ≤2 s, no máximo 1 suspenso na
  v1, **nunca matar sem avisar**; sob pressão de memória, backup de save
  antes de oferecer fechar. Jogo online/anti-cheat que proíbe freeze fica
  fora.
- No Android real: freezer/cgroup + LMK configurado na ROM; como app comum
  na stock, só dá para prometer o fluxo de UX, não o freeze garantido.

## 4. Biblioteca unificada

- Android, ports, emuladores e camada PC numa grade só, com “continuar
  jogando”, coleções (Favoritos/Ports/Emuladores/Leves/Pesados) e capa por
  jogo. Capas são metadados locais/do usuário; nada de baixar asset
  protegido sem licença.

## 5. Cache de shader por jogo

- Chave inclui jogo + sha256 do Turnip + resolução + versão do driver
  (`shader_cache_key`), teto padrão 1 GB/jogo, eviction LRU, invalidação ao
  trocar Turnip/update. Prewarm só em preset `verified`.
- Objetivo: acabar com travada de compilação na primeira visita à cena,
  sem cache velho de driver errado.

## 6. Backup automático de saves

- Versões com sha256 (padrão: manter 10), gatilhos: antes de update, ao
  suspender e diário se jogou. Rotação testável em `backup_rotation`.
- **Teste de restauração é obrigatório**: backup que nunca restaurou não é
  backup (mesma regra da fase 0 do firmware).

## 7. OTA assinado com rollback

- Canais stable/beta, assinatura própria, slots A/B: falha de boot volta
  sozinho ao slot anterior; crashes repetidos em 24h oferecem rollback;
  slot novo só vira “bom conhecido” após 24h limpas (`ota_decision`).
- **Sem backup de saves verificado, sem OTA.** Nunca relock de bootloader
  sem AVB confirmado.

## 8. Eficiência

- Teto de **watts por jogo** além de teto de clock (campo `power_cap_w`,
  nasce `null` até medir), frame cap casado com refresh (ex.: 40 fps em
  painel a 120 Hz) e background freeze por perfil.

## O que falta para sair do protótipo

Inventário read-only do aparelho (sensores/fan/OPPs reais), baseline
BOTW/TOTK, firmware stock da AYN + restauração confirmada e backup
verificado — os gates da fase 0 continuam mandando. Implementação Android:
launcher Compose como HOME + serviço privilegiado pequeno na ROM para
perfil/fan/refresh/Turnip; overlay via camada do sistema, não app comum.
