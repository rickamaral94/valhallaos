# Autotune do Turnip no BOTW, 27/12/2026, 06:01 a 06:13
Odin 2 Portal, firmware original, 680 MHz, modo Normal, ventoinha 4, cabo ligado, limite de 60 FPS, Grande Plato (salvamento de 24/12 06:26), Link parado.
Turnip Amaral 5.9.19.2, app 0.8.2-amaral.42. Jogo reiniciado a cada braco; 36 s descartados e 6 leituras de ~2,6 s. So quadros do jogo (SurfaceFlinger).

| Braco | Rodadas | FPS |
|---|---|---|
| normal | 1 e 6 | 49,1 a 49,7 |
| profiled | 2 e 5 | 48,6 a 49,4 |
| prefer_sysmem | 3 | 48,9 a 49,3 |
| prefer_gmem | 4 | 35,5 a 35,8 |

- Nenhuma opcao ganhou do normal. A opcao foi lida: prefer_gmem mudou muito, e o log do jogo mostra o valor.
- Calor maximo lido: CPU 78,9 C, GPU 66,7 C. Configuracao devolvida e conferida; salvamentos iguais.
- Uma cena so; sysmem e gmem com uma rodada cada.
- Medidas brutas: autotune-1.txt e perf-diag-*.txt.

## Pedido de driver novo, 27/12/2026
- Pedido: PR 3, issuecomment-8120631373. Resposta: issuecomment-8120649936.
- O driver do Odin (sha256 b0f4028b...) e a compilacao local da 5.9.19.2 entregue em 19/12; mesmo codigo da release. Usar o mesmo arquivo nos bracos A do A/B/A.
- inplace_reads ja estava ativo no BOTW (inplace_breaks 38, feedback_copies 0): nao ha ganho a buscar ai.
- Em preparo: Mesa atual, RB_CCU_CNTL so no pipe BR, mudancas isoladas para os passes 1600x900. Sai como pre-release depois que o usuario confirmar com o agente Turnip.
