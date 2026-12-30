# Sistema da AYN x LineageOS no Odin 2 Portal (26/12/2026)

> Levantamento feito antes da instalação. O Valhalla roda na LineageOS desde 29/12/2026; o resultado está em `../ayn-report.md`.

Decisão do dono: base LineageOS, sem perder o que o Odin já faz hoje.

Fontes: AYN = lido neste aparelho (firmware 338) e nos textos dos apps da AYN.
LineageOS = código oficial, ramo lineage-24.0 (odin2portal, qcs8550-common, hardware/ayn, kernel).
**Nada da coluna LineageOS foi testado no aparelho.** "Vem" = existe no código. "Não achei" = não apareceu no que li.

| Função | AYN hoje | LineageOS | Situação / o que fazer |
|---|---|---|---|
| Botões, analógicos, gatilhos | sim | driver próprio | Vem. Testar |
| Estilo Xbox / Nintendo | sim | sim | Vem |
| Gatilho analógico, digital ou ambos | sim | sim, com ponto de acionamento | Vem |
| M1 e M2 | sim | sim, 30 ações | Vem. Reconfigurar |
| Calibração de analógicos e gatilhos | sim | sim | Vem. Refazer após instalar |
| Zona morta ajustável | sim (15% hoje) | sai da calibração, sem ajuste manual | Parcial |
| Desativar analógicos | sim | sim ("Ignore input") | Vem |
| Inverter analógico; analógico como direcional | sim | não achei | Falta |
| Mapear botões para toque na tela | sim, com perfis | não achei | Falta |
| Turbo e mouse virtual | sim | não achei | Falta |
| Luzes RGB | sim | sim, até por LED | Vem |
| Ventoinha automática | sim | sim, 7 degraus de 55 a 85 °C | Vem |
| Ventoinha: modos e curva própria | sim | não achei | valhallad já controla os níveis; falta a curva própria |
| Modos de desempenho | 3 | não como na AYN | valhallad (4 modos) |
| Desempenho por jogo | sim | não como na AYN | Launcher + valhallad |
| Fixar clock de CPU/GPU | sim | não achei | Fora do projeto por segurança |
| Proteção térmica do chip | sim | serviço térmico da Qualcomm | Vem. Comparar medindo |
| Limite de carga (80%) | sim | controle de carga da LineageOS | Vem. Testar |
| Carga separada (jogar sem usar a bateria) | sim | não confirmado | Testar |
| Limitar corrente de carga | sim | não achei | Falta |
| FPS, CPU, GPU e temperatura na tela | sim | não achei | Falta (só desenhado no projeto) |
| Painel flutuante durante o jogo | sim | não achei | Falta |
| Captura e gravação de tela | sim | do próprio Android | Vem |
| Tela 60/120 Hz | sim | sim | Vem |
| Proteção OLED (pixel shift/refresh), preto profundo | sim | não achei | Falta |
| Vídeo por USB-C | sim | ligado no kernel | Vem. Testar |
| Escolher resolução/Hz da TV; apagar a tela do Odin | sim | não achei | Falta |
| Vibração | sim, com força | driver presente | Testar |
| Equalizador e perfis de som | sim | não confirmado | Testar |
| Forçar paisagem | sim | não achei | Falta |
| Home duas vezes para sair | sim | não achei | Falta |
| Bloqueio e controle de apps em segundo plano | sim | diferente | Avaliar |
| Rodar script como root | sim | não | Fora de propósito |

## Dá para copiar os apps da AYN?
Não diretamente:
- dependem do serviço root da AYN (pservice), que a LineageOS não tem;
- usam caminhos do kernel dela (gpio5_pwm2 na ventoinha, sn3112 nas luzes); a LineageOS usa outros (pwm-fan, htr3212);
- são proprietários e não podem ir para o repositório público.
O caminho é refazer as funções no Valhalla. Os arquivos de hardware da AYN de que a LineageOS precisa já vêm nela.

## O que pode quebrar na troca
1. O controle muda de identidade: hoje "Xbox Wireless Controller" (2020:0112); na LineageOS, 045e:028e. Emuladores podem pedir novo mapeamento.
2. Apps do Google não vêm. O pacote precisa entrar durante a instalação.
3. Netflix, Disney+, Prime Video, Max e outros podem recusar o sistema ou baixar a qualidade. Não testado.
4. O driver gráfico pode mudar: refazer os testes por jogo.
5. Instalar apaga a memória interna.

## Ajustes atuais, para reproduzir
fan_mode=4, fan_speed=100, performance_mode=2; tela fixa em 120 Hz; zonas mortas 0,15;
flip_button_layout=1; M1=98 e M2=101 (códigos da AYN); vibração 0,2; luzes desligadas;
force_landscape=1; proteção de Home ligada; carga separada desligada.

## Lista de testes (igual nos dois sistemas)
Marcar OK, falhou ou diferente em cada coluna:
- [ ] todos os botões, analógicos, gatilhos, M1/M2 | AYN: ___ | LineageOS: ___
- [ ] controle em cada emulador e port instalado | AYN: ___ | LineageOS: ___
- [ ] vibração, luzes, giroscópio | AYN: ___ | LineageOS: ___
- [ ] ventoinha: liga, sobe e desce com a temperatura | AYN: ___ | LineageOS: ___
- [ ] carga, limite de 80%, carga separada | AYN: ___ | LineageOS: ___
- [ ] som: alto-falantes, fone P2, Bluetooth, USB | AYN: ___ | LineageOS: ___
- [ ] TV por USB-C: imagem, som, 60 e 120 Hz | AYN: ___ | LineageOS: ___
- [ ] Wi-Fi, cartão SD, suspender e acordar | AYN: ___ | LineageOS: ___
- [ ] streaming: abre e em que qualidade | AYN: ___ | LineageOS: ___
- [ ] FPS, tempo de quadro, temperatura e bateria (3 repetições) | AYN: ___ | LineageOS: ___
