# Curva de volume do Portal (28/12/2026)
Tabela original lida na copia do firmware V1.0.0.338 (`/vendor/etc/default_volume_tables.xml`). Volume de musica e jogos, 15 passos, em dB (0 = maximo).

| Passo | 1 | 2 | 3 | 4 | 5 | 6 | 8 | 10 | 12 | 15 |
|---|---|---|---|---|---|---|---|---|---|---|
| Alto-falante AYN | -50 | -42 | -36 | -29 | -24 | -19 | -12 | -7 | -4 | 0 |
| Alto-falante novo | -34 | -32 | -29 | -27 | -24 | -22 | -17 | -12 | -7 | 0 |
| Fone AYN | -47 | -36 | -27 | -19 | -14 | -11 | -7 | -5 | -3 | 0 |

- Problema: saltos de 5 a 8 dB no alto-falante no comeco e so 1 a 2 dB no fim. No fone, saltos de 8 a 11 dB.
- `stock/scripts/volume.sh` usa degraus iguais: ~2,4 dB no alto-falante, ~2,8 dB no fone. O maximo continua igual.
- Nada do firmware e gravado: a tabela nova cobre a da AYN enquanto o Odin esta ligado.
- Fixo: `inst-volume.sh instala` poe `volume.sh` em /data/valhalla e o `boot_start.sh` liga a curva a cada partida. So instala se o servico de som confirmar a curva nova. O som reinicia por um instante depois que o Android abre.
- Desligar pelo PC: `adb shell settings put global valhalla_volume 0` e reiniciar. Remover: `inst-volume.sh remove`.
- Instalacao, partida, desligamento, falhas e remocao conferidos no PC com a tabela real e comandos simulados. Falta ouvir no Odin e confirmar que o firmware aceita a troca.
- 30 passos em vez de 15: nao feito. O aviso de volume alto do fone, se ativo, passaria a aparecer mais cedo, e uma partida em que a opcao nao entrasse poderia voltar com o volume no maximo.
