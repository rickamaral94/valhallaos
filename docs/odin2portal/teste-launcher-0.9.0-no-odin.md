# Launcher 0.9.0 no Odin (26/12/2026)

Instalado como app comum; o launcher padrão continua o da AYN.

## Passou
- Abriu em 0,28 s, sem queda. Abas e menu lateral (R3) respondem a comandos de controle enviados pelo PC.
- 13 jogos e 30 aplicativos encontrados.
- Memória do launcher: 153 MB (uma leitura).

## A corrigir
- Barra do Android por cima, com relógio repetido.
- Emuladores aparecem como jogos.
- Aba Energia marca Balanceado e 60 Hz, mas é só prévia: a tela estava em 120 Hz.
- 12 de 141 quadros atrasados (8,5%); amostra curta, com o app recém-aberto.
- CPU, GPU, chip e ventoinha sem leitura no sistema original.

## Não testado
- Abrir jogos, painel sobre o jogo, pastas de ROMs, TV, controle físico, uso longo.
- Diagnóstico como root: copiado, ainda não executado.

## Limpeza (nada apagado ainda)
- Interno: 379 de 457 GB usados. Cartão: 855 de 929 GB.
- Eden: eden_gpu.log com 10,5 GB; o registro de GPU está ligado e volta a crescer.

## Atualização: limpeza e diagnóstico feitos
- Apagados os itens aprovados (inclui Download/logs com um .csv do mesmo teste). Interno: 379 -> 367 GB. Cartão: 855 -> 832 GB.
- Diagnóstico como root: ver valhalla-diagnostico.txt. O root pode gravar em /data e nos controles de GPU, CPU e memória (permissão vista; nenhuma gravação testada).
- "Run script as Root" envia cada linha como comando separado: o arquivo escolhido precisa ter uma linha só, chamando o script completo em /data/local/tmp. ultra-ligar.sh e os demais ainda precisam disso.
- CPU com mínimo = máximo nos 3 grupos (2016/2803/3187 MHz) e GPU com piso no nível 1 (615 MHz) no modo atual da AYN.
- SELinux desligado (0) no sistema atual.
