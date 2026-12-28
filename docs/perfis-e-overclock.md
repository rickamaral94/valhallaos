# Modos de energia — Valhalla OS

Fonte única: `config/profiles.json`, espelhada em `supervisor/src/policy.cpp`
(comparados por `supervisor/tests/test_parity.py`) e no launcher. Protótipo:
nada aqui escreve no aparelho.

| Modo | CPU prime (X3) | CPU performance | GPU | Tela | Uso |
|---|---:|---:|---:|---:|---|
| **Econômico** | 1.977,6 MHz | 1.651,2 MHz | 401 MHz | 60 Hz | bateria e silêncio |
| **Balanceado** | 2.726,4 MHz | 2.323,2 MHz | 550 MHz | 60 Hz (até 120) | padrão |
| **Performance** | 3.187,2 MHz | 2.803,2 MHz | 680 MHz | 120 Hz | topo original do chip |
| **Ultra Performance** | 3.187,2 MHz | 2.803,2 MHz | **719 MHz** | 120 Hz | Performance + GPU em overclock |

- Medido em 27/12/2026: neste Odin 2 Portal, 719 MHz não funciona (o jogo cai para ~1 FPS) e 692 MHz
  funciona. No firmware da AYN o Ultra usa 692 MHz; o 719 desta tabela é só do plano da ROM.
- São tetos: o sistema continua baixando o clock quando o jogo não precisa.
- Todos os valores são degraus que existem nas tabelas do QCS8550. Os núcleos
  de eficiência ficam sempre no original (2.016 MHz).
- Os tetos do Econômico e do Balanceado são ponto de partida, a ajustar por
  medição de consumo no aparelho.
- O painel vai até 120 Hz (60, 90 e 120). Para 40 fps, usar 120 Hz; para 45,
  usar 90 Hz.

## Ultra Performance

Só existe com o patch `kernel/for-galaxy/`. Sem ele, a GPU para em 680 MHz e o
Ultra equivale ao Performance. A CPU não sobe: ver o motivo no README do patch.

Para entrar: confirmação por jogo, bateria ≥40%, chip ≤70 °C,
bateria ≤45 °C (candidato) e sensor válido. Funciona fora da tomada; para voltar a
exigir carregador, use `requires_charging` no config e em `policy.cpp`.

| Durante o jogo | Ação |
|---|---|
| ≥78 °C ou bateria <40% | volta para Performance |
| ≥85 °C | Balanceado + fan 100% até ≤65 °C |
| Sensor inválido ou falha de escrita | Balanceado + fan 100% |

Depois de sair por qualquer desses motivos, o Ultra só volta em nova sessão
com ≤65 °C, para não ficar oscilando.

## Proteção dos outros modos

Abort em 82 °C (Econômico), 84 °C (Balanceado) e 86 °C (Performance), com fan
a 100% até ≤65 °C. Emergência nunca sobe o teto: o Econômico continua
Econômico. Bateria abaixo do mínimo do modo (5/10/20%) desce um modo.

## Quando o Ultra é aprovado

1. Mesma cena, câmera fixa, brilho, tela, Turnip e resolução.
2. Alternar Performance/Ultra/Performance/Ultra, descartando o aquecimento.
3. Decidem as janelas de 15 e 30 min, não o pico de 60 s.
4. Exige ganho sustentado ≥2% em 1% low ou em GPU ms, acima do ruído, sem
   abort, crash ou artefato. O ganho teórico máximo é 5,7%.
