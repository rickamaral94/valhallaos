# Turnip 5.10.20.1 no Odin 2 Portal (27/12/2026)
BOTW 0.8.2-amaral.42, Grande Plato, parado, GPU limitada a 680 MHz, imagem vendor_boot 692. Arquivo da release Standard (zip d4f44bdb..., ELF 95fc45c1...).
| Rodada | Driver | FPS |
|---|---|---|
| 1, 4, 7 | 5.9.19.2 (ELF b0f4028b) | 49,3 / 49,5 / 49,2 |
| 2, 5, 6, 8 | 5.10.20.1 (br) | 50,4 / 50,6 / 50,5 / 49,8 |
| 3 | 5.10.20.1 com TU_A7XX_CCU_CNTL=both | 50,2 |
- Ganho ~2%; o Mesa novo responde por quase tudo.
- AHB: com br o 0x8e07 some, mas aparece 0x8e01 (RB_RBP_CNTL). ~340/s no novo (br e both), ~370/s no antigo. O kernel limita o log a 10 linhas por 5 s: a taxa vem de "callbacks suppressed".
- Imagem igual; sombra no gramado e nuvem do jogo (tambem com o driver antigo). Saves iguais. Driver antigo devolvido.
- Nao testado: TOTK, Eden, Cemu, ARMSX2.
