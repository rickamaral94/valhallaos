# Equalizador do Portal (28/12/2026)
Lido no firmware V1.0.0.338: o com.odin.settings tem equalizador, mas so o aplica no modelo "AYN Thor" e com 10 faixas. A biblioteca do Portal traz 5 (60, 230, 910, 3600 e 14000 Hz), entao destravar o menu nao basta.

- `android/som/ValhallaSom.java`: processo ligado por `som.sh`, efeito na sessao 0 (tudo que o Android mistura). Motor `fino` (32 faixas) ou `simples` (as 5 do sistema). Ajuste separado para alto-falante e fone; na TV, nenhum. So diminui faixas, para nao distorcer.
- `android/som/MedirSom.java` e `medir.sh`: o Odin toca varreduras e o microfone do PC grava. Calcula a resposta em 1/3 de oitava, corrige 70% do desvio e recusa gravacao com ruido, estouro ou volume automatico. A gravacao e apagada no fim.
- `som.sh atraso`: diz se o Android ainda da o caminho rapido de audio e quantos ms demora. Rodar com o equalizador ligado e desligado.
- `inst-som.sh volume|equalizador|remove`: deixa fixo ou volta ao original.

## Conferido no PC
Alto-falante simulado com eco e ruido: erro maximo de 1,4 dB acima de 250 Hz; ruido, estouro, volume automatico e silencio recusados. Ligar, partida, falha e remocao simulados com comandos falsos.

## Falta no Odin
Se o firmware aceita o efeito, se o atraso atrapalha jogos, a medida real e o ouvido do usuario. O microfone do notebook nao e calibrado: a medida e guia. Fone nao da para medir assim; o ajuste e de ouvido.

Ordem: medir sem equalizador, ouvir com e sem, `atraso` com e sem, testar um jogo e so entao fixar.

## Queixa do usuario (28/12/2026): falta grave e som de lata, no alto-falante
Pontos de partida para ouvir: `som-suave.cfg` e `som-forte.cfg` (cortam 2 a 4 kHz, preservam 160 a 315 Hz). A medida decide os numeros finais. Abaixo do que o alto-falante alcanca, nao forcar: so distorce.

## No Odin (28/12/2026, de longe)
- A curva de volume foi aceita, e o usuario aprovou a subida no alto-falante. Ligada so ate reiniciar.
- O firmware so aceita o `DynamicsProcessing` na variante de resolucao de frequencia. A outra, usada antes, falhava. `som.sh` travava ao conferir processo ja encerrado. Os dois corrigidos.
- Com o equalizador fino, o sistema tira o caminho rapido: atraso medido de 104 ms para 140 a 150 ms (trilha de teste, buffer de 3844 quadros). Falta ouvir, testar em jogo e decidir se fica fixo.
