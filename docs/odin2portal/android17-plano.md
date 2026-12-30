# Valhalla OS com Android 17 no Odin 2 Portal

Decisão de 29/12/2026: a base volta a ser o LineageOS 24.0 (Android 17), que é
oficial para `odin2portal`. O sistema da AYN deixa de receber ajustes.
**Instalado no Odin em 29/12/2026.** O texto abaixo é o plano, escrito antes; o resultado está em
`../ayn-report.md`.

## Hardware
| Parte | Na LineageOS | Falta no Valhalla |
|---|---|---|
| Ventoinha | `pwm-fan`, 9 níveis (0 a 8); o kernel sobe um degrau a cada 5 °C, de 55 a 85 °C | curva própria pronta no `valhallad` e em Energia, no launcher; falta testar no aparelho |
| Luzes dos analógicos | `htr3212`; app AynParts com modo global, por lado e por LED | prontas no `valhallad` e em Configurações > Luzes: liga, brilho, cor do jogo, do modo ou da pessoa; falta testar no aparelho |
| Controles | driver próprio, M1/M2, Xbox/Nintendo, gatilhos, calibração | conferir em cada emulador |
| Wi-Fi e Bluetooth | incluídos | manter; conferir controle e fone |
| Launcher | falava com a Ponte (sistema da AYN) | usar o `valhallad` no lugar dela |

## Celular
O Portal não tem modem ativo: o chip se declara `apq`, o modem fica desligado e os
serviços de rádio param sozinhos. A LineageOS dele já usa a configuração só Wi-Fi e
não traz os arquivos de rádio. Tirar o resto limpa menus e aplicativos; o ganho de
memória e bateria só pode ser dito depois de medido.

Visto dentro da imagem de 28/12/2026: não há discador, aplicativo de mensagens,
IMS, RIL, NFC nem serviço de GPS. Sobram TeleService, MmsService, SimAppDialog,
WAPPushManager, TelephonyProvider, SecureElement e EmergencyInfo.

- Desligar, testando um a um: MmsService, SimAppDialog, WAPPushManager, EmergencyInfo.
- Não mexer sem teste: TeleService e TelephonyProvider, consultados pelo sistema.
- Opcionais para a pessoa escolher: agenda, relógio, gravador, música, galeria, navegador.
- Manter: Wi-Fi, Bluetooth, som, TV por USB-C, sensores, cartão, atualizações, DRM.
- Não remover às cegas a base de telefonia do Android: aplicativos e o próprio sistema a consultam.

## Etapas
1. Montar o pacote sobre a imagem oficial (`rom/package`), conferir no PC. Não toca no Odin.
2. Copiar os dados do Odin: salvamentos, configurações, jogos compilados, aplicativos. Conferir arquivo por arquivo.
3. Ter o caminho de volta: firmware da AYN conferido, driver USB da Qualcomm, cópia do `persist`.
4. Instalar, com a pessoa ao lado do aparelho, cabo USB e um sim na hora. Apaga a memória interna.
5. Testar a lista de `comparacao-ayn-x-lineageos.md` e só então ajustar desempenho.
