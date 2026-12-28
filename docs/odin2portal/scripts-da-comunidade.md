# Scripts da comunidade para o Odin 2 Portal (pesquisa de 28/12/2026)
Lido no codigo e nos README de cada projeto. Nada foi instalado nem testado no nosso Odin.

| Projeto | O que faz | Para nos |
|---|---|---|
| [AynRamScript](https://github.com/asa07-salihg/AynRamScript) (GPL-3) | Solta cache de arquivos e da mais RAM a GPU quando um jogo pesado abre | Candidato, so para jogo que fecha sozinho. O autor mediu menos travadas de memoria no BOTW/Eden com RAM reduzida a 8 GB, e FPS igual. O nosso tem 12 GB |
| [Thor Tuner](https://github.com/CamdenDk/thor-tuner) | Clocks pelo tempo real dos quadros, prioridade ao jogo, luz pela tela | Feito para o Thor, sem licenca no repositorio: so as ideias (piso automatico, prioridade) |
| [ClusterTune](https://github.com/AurelioB/ClusterTune), [HandyTuner](https://github.com/ElectricBits/HandyTuner) | Limites de clock e perfis por jogo | O launcher e o teto.sh ja fazem; dois programas no mesmo controle brigam |
| [8Gen2-Frequency-Limiter](https://github.com/TatshSiow/8Gen2-Frequency-Limiter) | Trava a CPU em 902/1651/1709 MHz | Nao: tira desempenho em tudo |
| [LMKD Killer](https://github.com/Lulech23/LMKD-Killer) | Afrouxa o Android que fecha apps por falta de memoria | Nao: parte sobrevive ao reinicio e o proprio autor chama de prova de conceito |

## Testes prontos (stock/scripts/medicao), conferidos so num Odin simulado no PC
- `testa-ajustes.sh`: cache L3, RAM, prioridade, uclamp e piso automatico da GPU, um por vez contra a base. Para em CPU 95, GPU 88, placa 70 ou bateria 43 C e devolve tudo.
- `testa-leitura.sh`: blocos de memoria do jogo contra o limite (65530) e velocidade de leitura.

Ordem: Red Dead parado (`B L B P B U B`), Odyssey correndo (`B F B`, N=8), blocos no TOTK, Eden e recomps, leitura do cartao.
So entra no teto.sh o que ganhar da base nas repeticoes, e com autorizacao.
