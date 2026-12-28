# Curva de volume do Portal (28/12/2026)
Tabela original lida na copia do firmware V1.0.0.338 (`/vendor/etc/default_volume_tables.xml`). Volume de musica e jogos, 15 passos, em dB (0 = maximo).

| Passo | 1 | 2 | 3 | 4 | 5 | 6 | 8 | 10 | 12 | 15 |
|---|---|---|---|---|---|---|---|---|---|---|
| Alto-falante AYN | -50 | -42 | -36 | -29 | -24 | -19 | -12 | -7 | -4 | 0 |
| Alto-falante novo | -34 | -32 | -29 | -27 | -24 | -22 | -17 | -12 | -7 | 0 |
| Fone AYN | -47 | -36 | -27 | -19 | -14 | -11 | -7 | -5 | -3 | 0 |

- Problema: saltos de 5 a 8 dB no alto-falante no comeco e so 1 a 2 dB no fim. No fone, saltos de 8 a 11 dB.
- `stock/scripts/volume.sh` usa degraus iguais: ~2,4 dB no alto-falante, ~2,8 dB no fone. O maximo continua igual.
- Temporario: `desliga` ou reiniciar volta ao original. Se o som nao voltar, o script desfaz sozinho.
- Logica conferida no PC com a tabela real e comandos simulados. Falta ouvir no Odin e confirmar que o firmware aceita a troca.
- Mais passos (30 em vez de 15) exige mudar uma opcao antes de o Android subir; fica para depois.
