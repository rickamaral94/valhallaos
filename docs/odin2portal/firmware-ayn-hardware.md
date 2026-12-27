# O que a AYN controla no hardware e o que mudamos, 27/12/2026
Odin 2 Portal, firmware V1.0.0.338. Leitura completa: build/os/retrato.txt.

| Parte | Como a AYN deixa | Avaliacao |
|---|---|---|
| CPU | maximo 2016/2803/3187 MHz em todos os modos; os modos so sobem o piso (902/1651/1843 no Normal) | piso alto demais parado |
| RAM | travada em 4224 MHz em todos os modos, ate com a tela apagada | gasto sem uso; AYN regrava a cada ~8 s |
| Cache L3 e LLCC | livres (307-1804 e 300-1066 MHz) | nao mexer |
| GPU | maximo 680; piso 401 MHz no Normal | piso alto demais parado |
| Calor | GPU 95 C, placa 78 C, CPU 108-115 C | nao mexer |
| Memoria | zram 4 GB lzo-rle, swappiness 100, MGLRU desligado, max_map_count 65530 | sobra memoria; max_map_count pode importar em emulador, nao testado |
| Disco | bfq, leitura antecipada de 512 KB | nao medido |

## Ajuste: stock/scripts/teto.sh
Cada modo passa a ser um teto; o piso vai ao minimo do chip. Some ao reiniciar; `desliga` devolve os valores da AYN (conferido).

| Modo | CPU pequena/media/grande (MHz) | GPU (MHz) |
|---|---|---|
| Economico | 1344 / 1651 / 1978 | 401 |
| Balanceado | 1786 / 2323 / 2726 | 550 |
| Performance e Ultra | 2016 / 2803 / 3187 | 680 |

## Medido
- Parado no launcher, tela ligada, 3 rodadas alternadas, entrada USB com bateria cheia: medianas 0,59/0,59/0,52 W sem, 0,44/0,41/0,41 W com (cerca de 25% menos).
- BOTW, modo Performance, 2 rodadas: 48,3-48,4 FPS sem e 48,4 com; p95 25,1 ms nos dois. RAM variou de 2736 a 4224 MHz em vez de ficar travada.
- BOTW, consumo no Performance: sem diferenca clara (7,7-8,1 W sem; 7,6-8,2 com).
- BOTW, Balanceado: 48,4 FPS sem teto e 39,0 com teto (GPU 550 MHz); cerca de 7,9 contra 5,8 W, uma rodada.
- Calor maximo: CPU 88 C, GPU 66 C. Salvamentos iguais.

## Falta
- Jogos leves e de outros sistemas (PS1, PS2, PSP, Switch, TOTK), Economico em jogo, launcher 0.13.0 na tela (instalado; Odin bloqueado).
- Iniciar junto com o Odin: exige /data/boot_start.sh, nao criado.

## 27/12/2026, manhã: launcher 0.13.1, PS2 e overclock
- Teto ligado: o launcher mostra o teto de cada modo e os valores lidos no chip batem (1977/2726/3187 MHz na CPU; 401/550/680 na GPU). Antes não aparecia: a pasta do script ficava fechada para apps (corrigido, umask 022).
- PS2, Black, tela de título, ARMSX2 3.1, 120 Hz (Econômico em 60 Hz), 2 rodadas: 30 FPS sem teto, no Balanceado e no Econômico. GPU de 401 para 124 MHz; RAM de 4224 para 547 a 1555 MHz. p95 33,4 ms, com 2 de 6 leituras em 50,1 no Econômico. Energia: a leitura pelo cabo oscila demais, sem conclusão. Só a tela de título: não vale para o jogo em ação.
- Capa que abria a biblioteca do emulador: o launcher achava que o jogo continuava aberto depois de o emulador ter fechado. Corrigido na 0.13.1, usando a permissão DUMP dada por adb. Conferido: emulador fechado abre o jogo; jogo aberto volta para o mesmo processo.
- ARMSX2 foi atualizado para 3.1 às 10:05 pela tela do Odin, não por mim.
- PS1: não medido, a tela travou.

### Overclock, só leitura
- Tensões que o chip oferece para a GPU (cmd-db, gfx.lvl): 52 56 60 64 80 128 144 192 224 256 320 384 416 432. O 224 existe: a falha de ontem não foi por nível inexistente.
- Chips irmãos nas tabelas da Qualcomm (dtb 600/601): 719 em 224 e 746 em 256.
- Relato no XDA de sistema inutilizável acima de 692 MHz, visto só em trecho de busca (o site bloqueou a leitura).
- Preparada, NÃO gravada: stock-ultra/vendor_boot_b-escada.img (719 em 256, 692 em 224, 680 em 192; saem 615 e 550). 25 bytes diferentes. Ganho máximo teórico: 5,7% em 719, 1,8% em 692.

## Teto nos outros jogos (27/12/2026, imagem 692)
| Jogo | Sem teto | Com teto |
|---|---|---|
| PS1 Bugs Bunny e Taz (demonstracao, 5x) | 60 FPS, GPU 401, RAM 4224 | 60 FPS, GPU 124, RAM 547-1555 |
| TOTK (subsolo, parado, 30 reais + quadros gerados = 60) Balanceado | 60, GPU 475, RAM 4224, CPU grande 1843 | 60, GPU 475, RAM 2736-3686, CPU grande 595-2726 |
| TOTK Performance | 60, GPU 550 | 60, GPU 475 |
| TOTK Ultra | nao medido | 60, GPU 475 (nao foi ao maximo sem precisar) |

- Tela de bloqueio do launcher 0.14.0: aparece ao acender (tambem no apaga-acende de 0,1 s), A abre a senha do Android, volta ao launcher. Logo apos reiniciar ainda e a do Android.
| PSP God of War Ghost of Sparta (titulo) | 60, GPU 401, RAM 4224 | 60, GPU 295, RAM 547-1555 |
| Switch Celeste (titulo) | 60, GPU 401 | 60 (uma leitura 56,9 na abertura), GPU 295 |
| Switch Crash N. Sane (abertura/titulo) | 30, GPU 401 | 30, GPU 220 |

- Telas iniciais, nao jogo pesado. PS2 so na tela inicial do Black (antes). Falta jogo pesado de verdade.
- Eden atualizado em 26/12 fechava ao abrir o Crash N. Sane (assert "Unimplemented cull face=1", SIGSEGV) por causa do cache de graficos de 13/12. Pasta 0100d1b006744000 renomeada para -antigo em files/cache/shader: abriu. Outros jogos com cache antigo podem ter o mesmo problema.

## TOTK a 60 quadros reais, sem geracao de quadros (pedido do usuario, mesma cena, 5.9.19.1)
| Modo | Sem teto | Com teto |
|---|---|---|
| Balanceado | 60, GPU 692 a 83% | 60, GPU 550 a 98-99% (sem folga) |
| Performance | 60, GPU 692 a 84% | 60, GPU 680 a 84% |
| Ultra | - | ver medir-totk60.txt |
- Cena parada na caverna. Pico de CPU 88,8 C no Performance.

## Inicio automatico do teto (instalado em 27/12/2026, autorizado)
- /data/boot_start.sh (chamado pelo pservice da AYN) e /data/valhalla/teto.sh, so root escreve. Registro em /data/valhalla/boot.log.
- Desligar pelo PC: adb shell settings put global valhalla_teto 0 e reiniciar. Religar: settings delete global valhalla_teto.
- Remover: apagar /data/boot_start.sh e /data/valhalla como root (Run script as Root) e reiniciar.
- Trava: depois de 3 partidas seguidas com menos de 3 min, nao liga.
- Testado por simulacao (ligar, desligar por settings, trava) e num reinicio de verdade (12:53): ligou em Balanceado antes da senha, menos de 1 min apos ligar.

## Launcher 0.14.1 e driver do TOTK (27/12/2026)
- Tela de bloqueio do Valhalla tambem logo apos reiniciar, antes da primeira senha (conferido 13:30). Teto ligou sozinho de novo.
- TOTK com Turnip 5.10.20.1: ~+4% de FPS medio que a 5.9.19.1 (relatorios/turnip/driver-totk.txt).

## PS2 em jogo com teto (27/12/2026, ARMSX2 3.1)
| Jogo | Cena | Sem teto | Balanceado | Economico | Performance |
|---|---|---|---|---|---|
| Spider-Man 2 | correndo na cidade | 29,9 FPS, GPU 401 MHz | 29,9, GPU 124 | 29,9, GPU 124 | 29,9 parado |
| NFS Most Wanted | corrida, carro PARADO na mureta (0 MPH) | 59,9 FPS, GPU 401 MHz | 59,9, GPU 348 | 59,7 e 59,9, GPU ate 401 | 59,9, GPU 348 |
- Teto nao tirou FPS. Quadros acima de 50 ms na medicao em movimento: nenhum. Um engasgo isolado de 134 ms no Spider-Man 2 parado (Balanceado), nao repetido.
- No Economico, NFS chegou a 401 MHz, o teto do modo, com 79% de uso.
- Saves (18 arquivos) iguais ao backup em backup/saves-ps2-20261227. Nao testados: God of War 2, Shadow of the Colossus, outras cenas.
- Dados: build/os/medir-ps2-*.txt
- NFS com o carro andando (acelera e da re, build/os/medir-ps2-nfs-mov.txt): ver arquivo; baixa velocidade, nao e corrida de verdade.

### PS2, jogos pesados do zero (27/12/2026)
| Jogo | Cena | Sem teto | Economico | Balanceado | Performance |
|---|---|---|---|---|---|
| God of War 2 | luta no salao inicial | 59,9 / 59,8 | 59,8 / 59,9 | 59,9 / 59,9 | 59,9 |
| Shadow of the Colossus | campo aberto, correndo | 31,5 / 33,9 | 31,1 / 30,1 | 30,2 / 31,4 | 30,0 |
- SotC varia com a cena, p95 33,4 e p99 50,1 ms iguais com e sem teto. Primeiro colosso nao alcancado. GPU ate 82% de 401 MHz no Economico.
- O cabo USB caiu durante o SotC; o Odin nao reiniciou e o teste terminou nele mesmo.

### Switch e PSP pesados (27/12/2026)
| Jogo | Cena | Sem teto | Economico | Balanceado | Performance |
|---|---|---|---|---|---|
| God of War: Ghost of Sparta (PSP) | luta na chuva | 59,9 / 59,9 | 59,8 / 59,9 | 59,9 | 59,9 |
| Red Dead Redemption (Switch) | Armadillo, parado, mesma cena | 20,9 / 20,8 / 20,8 / 20,9 | 14,9 (andando, outra cena) | 18,2 / 18,4 | 21,0 / 20,8 |
| Super Mario Odyssey (Switch) | Cap Kingdom, correndo | 59,5 / 60,0 / 59,9 / 60,0 | 38,3 | 53,0 / 60,0 | 54,0 / 53,0 / 50,1 / 59,1 / 60,1 |
- RDR: limitado pelo processador (GPU em 220-295 MHz). Balanceado custa ~12%; Performance nao custa. CPU ate 94,3 C (limite combinado: 95).
- Odyssey: com o teto, FPS oscila mesmo em Performance e p95 e 25 ms (sem teto 16,7). Piso de GPU em 295 MHz NAO resolve sempre (53,5 / 58,2 / 60,0). Causa ainda nao provada; o firmware da AYN segura piso de 550 MHz na GPU e RAM em 4224 nesse modo.
- Eden atualizado em 26/12: cache de shaders antigo derruba o jogo ao abrir (queda em VideoCommon::LoadPipelines). Red Dead e Odyssey voltaram a abrir com o cache renomeado para "-antigo".
- Dados: build/os/medir-psp-gow.txt, medir-sw-*.txt, medir-piso-odyssey*.txt

### Correcao do teto: piso da GPU (27/12/2026)
Odyssey, Performance, vista inicial, parado, CPU e RAM com pisos da AYN; so muda o piso da GPU:
| Piso | 348 MHz (escolha do kernel) | 401 | 475 | 550 (AYN) |
|---|---|---|---|---|
| FPS | 51,3 / 51,4 / 51,7 / 51,5 | 56,0 / 57,0 | 60,0 / 59,9 | 59,9 / 60,2 |
- Causa: o kernel deixa a GPU lenta demais quando nao ha piso. mod_percent (130, 170) e pisos menores nao resolveram sempre.
- teto.sh novo: piso de 475 MHz so em Performance e Ultra. Correndo: 59,5 / 59,9 / 60,1 / 57,7, Ultra 59,9; sem teto 60,0 / 59,9 / 60,0 (medir-teto2.txt). Melhora muito, mas uma fase em quatro ainda ficou em 57,7.
- Balanceado e Economico seguem sem piso: jogo pesado pede Performance.
- A consulta do script a cada segundo nao afeta o ritmo dos quadros (testado pausando).
- Menu do jogo: troca de modo e "Liberar memoria" (268 MB com 4 apps no fundo; jogos e emuladores nunca sao fechados).
- 19 caches antigos do Eden renomeados para "-antigo".
- Gravado na partida em 27/12/2026 15:50 (md5 da88ced6...), o anterior ficou em /data/valhalla/teto-antigo.sh. Reinicio real em 27/12/2026 15:52: ligou sozinho, troca de modo OK.
- Liberar memoria apos o reinicio: funcionou (painel: 563 MB; 3 apps encerrados). A memoria livre lida logo antes e uns 7 s depois ficou igual (4055/4063 MB), com o jogo ainda carregando.
