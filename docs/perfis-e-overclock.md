# Perfis e overclock +5% — Valhalla OS v1

Fonte única: `config/profiles.json`. Protótipo dry-run: nada aqui escreve no
aparelho, altera frequência, fan ou voltagem. Antes de aplicar qualquer clock,
confirmar as OPPs reais do Odin 2 Portal Pro em inventário read-only e cumprir
os gates de backup + firmware stock da AYN.

## Clocks exatos de referência

Snapdragon 8 Gen 2 / Adreno 740:

| Bloco | Stock | Teto OC candidato | Delta |
|---|---:|---:|---:|
| CPU prime Cortex-X3 | 3.200 MHz | 3.360 MHz | +5,00% |
| GPU Adreno 740 | 680 MHz | 719 MHz | +5,74% |
| CPU performance A715/A710 | 2.800 MHz | 2.800 MHz | stock na v1 |
| CPU eficiência A510 | 2.000 MHz | 2.000 MHz | stock na v1 |

Honestidade de conta: 719 MHz é o teto candidato tipo bin Galaxy aprovado
como alvo; matematicamente é +5,74% sobre 680 MHz. Um +5,00% exato de GPU
seria 714 MHz. A v1 só sobe prime + GPU para limitar calor; os demais
clusters ficam stock.

**Atualização:** a árvore real do kernel do Portal mostrou que a GPU a 719 MHz
tem patch possível, com o corner da Qualcomm (`SVS_L2`, acima do de 680 MHz),
e que 3.360 MHz na CPU não tem caminho conhecido pelo kernel. Para a GPU, isso
substitui o "sem overvolt" abaixo. Ver `kernel/for-galaxy/README.md`.

## Etapas intermediárias

Nunca pular direto ao teto. Cada etapa só promove após validação sustentada
da anterior, sem crash, artefato ou abort.

| Etapa | Prime | GPU | Validação mínima |
|---|---:|---:|---:|
| OC0 Stock | 3.200 MHz | 680 MHz | baseline 10 min |
| OC1 | 3.240 MHz | 692 MHz | 10 min |
| OC2 | 3.280 MHz | 704 MHz | 10 min |
| OC3 | 3.320 MHz | 712 MHz | 15 min |
| OC4 máximo candidato | 3.360 MHz | 719 MHz | 30 min |

Se uma etapa exigir overvolt para existir ou ficar estável, ela não entra na
v1. **Sem overvolt** é regra dura, não preferência.

## Gates de entrada

- Opt-in explícito por jogo; nunca global permanente.
- Carregador conectado e bateria ≥40%.
- Temperatura inicial ≤70 °C após pré-resfriamento com fan a 100% por 60 s.
- Sensor térmico válido; leitura inválida/ausente bloqueia OC.
- Temperatura de bateria: gate candidato ≤45 °C, a confirmar com o sensor
  real do Portal Pro.
- Fan em curva agressiva do perfil Overclock desde o início.

## Gates em execução, abort e rollback

| Evento | Ação |
|---|---|
| ≥78 °C (suave) | descer um estágio OC |
| ≥82 °C (duro) | rollback para Performance stock 3.200/680 MHz |
| ≥85 °C (abort) | Balanceado + fan 100% até ≤65 °C |
| Carregador desconectado | rollback imediato para Performance stock |
| Bateria <40% | rollback para Performance stock |
| Sensor inválido | fallback Balanceado + fan 100% |
| Crash de GPU/driver ou artefato | rollback e estágio rejeitado neste aparelho |
| Revisão aos 15 min | continuar só com temperatura, frametime e bateria saudáveis |

Emergência nunca sobe o teto: se o perfil já é menor que Balanceado (Eco),
ele é mantido, com fan a 100%. A fan é sempre a primeira escrita. Estágio
perdido por calor não volta na mesma sessão.

Rollback é sempre para clock stock conhecido, nunca “tentar outro OC” no meio
de uma falha. Novo teste só após esfriar a ≤65 °C e registrar o motivo.

## A/B: pico não promove, sustentado promove

1. Mesma cena, câmera fixa, save, brilho, refresh, Turnip e resolução.
2. Alternar Stock/OC/Stock/OC; descartar aquecimento inicial.
3. **Pico:** janela de 60 s só para triagem. Pico bonito não promove etapa.
4. **Sustentado:** janelas de 15 e 30 min decidem. Registrar fps real, 1% low,
   frametime p95/p99, GPU ms, CPU main/render, clocks residentes, tempo em
   throttle, temperatura inicial/final/máxima, fan, bateria e Wh/h.
5. Promoção exige ganho sustentado ≥2% em 1% low ou redução ≥2% de GPU ms,
   acima do ruído entre repetições, sem abort/crash/artefato.
6. Se o ganho some após aquecer, o estágio é reprovado mesmo com pico alto:
   o teto útil é o sustentado, não o de benchmark curto.

## Perfis

| Perfil | Teto prime/GPU | Refresh padrão | Uso |
|---|---:|---:|---|
| Eco | 65%/60% do stock | 60 Hz | leves, bateria, silêncio |
| Balanceado | 85%/85% do stock | 60 Hz | padrão Valhalla OS |
| Performance | 3.200/680 MHz | 90 Hz | pesados no teto stock |
| Overclock | até 3.360/719 MHz por etapas | 90 Hz | experimento opt-in com gates |

Refresh casado com o jogo (40/45/60/90/120) e background não essencial
congelado continuam valendo em todos os perfis.
