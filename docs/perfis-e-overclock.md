# Modos de energia — Valhalla OS

Fonte única: `config/profiles.json`, espelhada em `supervisor/src/policy.cpp`
(comparados por `supervisor/tests/test_parity.py`) e no launcher.

| Modo | CPU prime (X3) | CPU performance | CPU eficiência | GPU | Tela | Uso |
|---|---:|---:|---:|---:|---:|---|
| **Econômico** | 1.977,6 MHz | 1.651,2 MHz | 1.344 MHz | 401 MHz | 60 Hz | bateria e silêncio |
| **Balanceado** | 2.726,4 MHz | 2.323,2 MHz | 1.785,6 MHz | 550 MHz | 60 Hz (até 120) | padrão |
| **Performance** | 3.187,2 MHz | 2.803,2 MHz | 2.016 MHz | 680 MHz | 120 Hz | topo original do chip |
| **Ultra Performance** | 3.187,2 MHz | 2.803,2 MHz | 2.016 MHz | **692 MHz** | 120 Hz | jogos pesados |

- São tetos: o sistema continua baixando o clock quando o jogo não precisa.
- Todos os valores são degraus que existem nas tabelas do QCS8550.
- 692 MHz só existe com uma imagem de GPU própria. Na LineageOS original o
  degrau não existe e o Ultra usa 680 MHz. 719 MHz não funciona neste aparelho
  (27/12/2026: o jogo cai para ~1 FPS).
- O painel vai até 120 Hz (60, 90 e 120). Para 40 fps, usar 120 Hz; para 45,
  usar 90 Hz.
- **Todos os números de calor e de jogo abaixo foram medidos no Android 13 da
  AYN.** No Android 17 ainda precisam ser medidos de novo.

## Ultra Performance

Só existe por jogo. Para entrar: bateria ≥20%, bateria ≤45 °C (candidato) e
sensor válido. Não há limite de temperatura do chip para abrir: quem cuida do
calor é a proteção abaixo, durante o jogo. Se a bateria cair do mínimo ou uma
escrita falhar, o jogo segue em Performance (ou Balanceado, na falha) e o Ultra
só volta em nova sessão.

Com o jogo aberto, o serviço também usa pisos:

| Piso | Quando |
|---|---|
| GPU 475 MHz | Performance e Ultra |
| RAM no máximo | Ultra, jogo aberto, tela ligada e sem calor forte |
| CPU performance 1.996,8 MHz | Ultra, plano Firme |
| Impulso do processador | Ultra, plano Impulso |

Fora do jogo todos voltam ao valor que o sistema tinha: nada fica preso alto.

## Plano do processador, por jogo

| Plano | Código | O que muda no Ultra | Jogos que já vêm com ele |
|---|---:|---|---|
| Normal | 0 | nada | os demais |
| Impulso | 1 | trabalho vai direto aos núcleos rápidos, com teto um pouco menor | Red Dead Redemption |
| Econômico | 2 | teto do Balanceado | BOTW, TOTK, Peanuts |
| Mais econômico | 3 | teto do Econômico | nenhum |
| Firme | 4 | piso nos núcleos performance | Link's Awakening |

Mario Wonder abre em Balanceado a 120 Hz. A escolha da pessoa sempre vence. A
lista está em `HeavyGames.kt`.

## Proteção de calor

A mesma em todos os modos, com leitura uma vez por segundo:

| Leitura | Ação |
|---|---|
| CPU ≥90 °C | processador desce um degrau (tetos do Balanceado; se já estiver neles, um degrau menor) |
| CPU ≥94 °C, já no primeiro degrau | tetos do Econômico |
| GPU ≥84 °C | GPU em até 550 MHz |
| 8 leituras seguidas com CPU ≤80 °C | sobe um degrau |
| 8 leituras seguidas com GPU ≤74 °C | GPU volta ao teto do modo |
| 5 leituras sem sensor | degrau mais baixo |

Enquanto um degrau do processador ou da GPU vale, a ventoinha fica a 100% e o
launcher mostra "Esfriando". O modo escolhido não muda. A regra anterior
derrubava o Ultra a 78 °C e o jogo inteiro a 86 °C, temperaturas normais num
jogo pesado neste aparelho; por isso saiu. Bateria abaixo do mínimo do modo
(5/10/20%) desce um modo.

## Quando o Ultra é aprovado

1. Mesma cena, câmera fixa, brilho, tela, Turnip e resolução.
2. Alternar Performance/Ultra/Performance/Ultra, descartando o aquecimento.
3. Decidem as janelas de 15 e 30 min, não o pico de 60 s.
4. Exige ganho sustentado ≥2% em 1% low ou em GPU ms, acima do ruído, sem
   crash ou artefato. O ganho teórico máximo de 680 para 692 MHz é 1,8%.
