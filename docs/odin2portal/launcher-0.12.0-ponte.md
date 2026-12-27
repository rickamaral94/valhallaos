# Launcher 0.12.0 + Ponte, 27/12/2026 (firmware original da AYN)

## Passou (no aparelho)
| No launcher | Modo da AYN | Ventoinha | Tela | Piso da GPU (min_pwrlevel) |
|---|---|---|---|---|
| Econômico | 0 Normal | 1 Silenciosa | 60 Hz | 4 |
| Balanceado | 0 Normal | 4 Inteligente | mantém | 4 |
| Performance | 1 Performance | 4 Inteligente | mantém | 2 |
| Ultra Performance | 2 High Performance | 5 Esporte | mantém | 1 |

- Caminho inverso: modo e ventoinha trocados pelo sistema aparecem no launcher em até 2 s.
- Modo por jogo (Black, PS2): abriu em Ultra, ficou em Ultra durante o jogo e voltou para Normal/Inteligente ao sair.
- Botões de ventoinha da tela Energia: Silenciosa, Inteligente e Esporte funcionam (velocidade conferida no sistema).
- A Ponte recusa chamadas que não venham do launcher.
- Corrigido: a AYN desliga a ventoinha ao entrar no modo Normal; o launcher agora a religa.

## Medido
- Abertura do launcher 0.11.0: 142-149 ms (primeira 191). Pré-compilado: 136-145 ms. Diferença pequena demais para contar como ganho.
- Memória: launcher 107 MB, Ponte 6 MB. Livre no console: 9,1 de 11,5 GB.

## Conclusão
- Os modos mudam o piso de velocidade, não o máximo. No BOTW pesado o limite é a GPU (99%, ~49 FPS).
- Com 9,1 GB livres em repouso, a memória não é o gargalo.

## Não testado
- Testes automáticos (falta o Robolectric no PC).
- Mudar o modo no meio de um jogo; mudança feita tocando no menu da AYN (simulei gravando o ajuste).
- Ajustes de sistema que exigem root; drivers Turnip mais novos; FPS com a 0.12.0.

## Leitura como root (só leitura, 27/12/2026, modo Balanceado, sem jogo)
- CPU mín/máx (MHz): 902/2016, 1651/2803, 1843/3187.
- GPU: 124 a 680 MHz; máximo liberado 680, o topo da tabela de fábrica.
- Memória RAM: 4224 MHz no momento da leitura; mínimo configurado 547 MHz.
- MGLRU (forma mais nova de o Linux escolher o que tirar da RAM): existe no kernel e está desligado (0x0000).
- Nada foi alterado.
